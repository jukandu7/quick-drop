package com.example.quickdrop.controller;

import org.springframework.stereotype.Service;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * In-memory limits for this single-host app. Reservations precede PIN hashing.
 * Besides per-client cooldowns, a global count of consecutive wrong PINs locks
 * remote sign-in entirely until the owner unlocks it from the host computer,
 * so rotating addresses cannot brute-force the PIN.
 */
@Service
public class LoginThrottle {
    private static final long MINUTE = Duration.ofMinutes(1).toNanos();
    private static final long IDLE_RESET = Duration.ofMinutes(30).toNanos();
    private final LongSupplier ticker;
    private final Map<String, Client> clients = new HashMap<>();
    private final ArrayDeque<Long> globalAttempts = new ArrayDeque<>();
    private int inFlight;
    static final int LOCKOUT_FAILURES = 10;
    private int consecutiveFailures;

    public LoginThrottle() {
        this(System::nanoTime);
    }

    LoginThrottle(LongSupplier ticker) {
        this.ticker = ticker;
    }

    /** Zero reserves an attempt; a positive value is Retry-After in seconds. */
    public synchronized long acquire(String address) {
        long now = ticker.getAsLong();
        clients.values().removeIf(client -> now - client.lastAttempt >= IDLE_RESET);
        while (!globalAttempts.isEmpty() && now - globalAttempts.peekFirst() >= MINUTE) {
            globalAttempts.removeFirst();
        }
        Client client = clients.get(address);
        if (client != null && client.cooling && now - client.blockedAt < client.delay) {
            return seconds(client.delay - (now - client.blockedAt));
        }
        if (globalAttempts.size() >= 30) {
            return seconds(MINUTE - (now - globalAttempts.peekFirst()));
        }
        if (inFlight >= 2) {
            return 1;
        }
        // Reject new clients at capacity rather than evicting active cooldowns.
        if (client == null) {
            if (clients.size() >= 4096) {
                return 60;
            }
            client = new Client();
            clients.put(address, client);
        }
        client.lastAttempt = now;
        client.cooling = false;
        if (++client.attempts == 5) {
            client.attempts = 0;
            client.delay = client.delay == 0 ? MINUTE : Math.min(client.delay * 2, 15 * MINUTE);
            client.blockedAt = now;
            client.cooling = true;
        }
        globalAttempts.addLast(now);
        inFlight++;
        return 0;
    }

    public synchronized void complete() {
        inFlight--;
    }

    /** A wrong or malformed PIN. Enough in a row, from anywhere, locks remote sign-in. */
    public synchronized void recordFailure() {
        if (consecutiveFailures < LOCKOUT_FAILURES) consecutiveFailures++;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
    }

    public synchronized boolean isLocked() {
        return consecutiveFailures >= LOCKOUT_FAILURES;
    }

    /** Only the owner, from the host computer, may call this (or a restart). */
    public synchronized void unlock() {
        consecutiveFailures = 0;
        clients.clear();
        globalAttempts.clear();
    }

    /**
     * One device can hold a whole IPv6 /64, so those addresses share a limit.
     * IPv4 and anything unparsable are keyed by the literal address.
     */
    public static String clientKey(String address) {
        // Only IPv6 literals contain ':'; this also keeps getByName from doing a DNS lookup.
        if (address == null || address.indexOf(':') < 0) return address;
        try {
            InetAddress parsed = InetAddress.getByName(address);
            if (parsed instanceof Inet6Address) {
                byte[] bytes = parsed.getAddress();
                StringBuilder key = new StringBuilder("v6/64:");
                for (int i = 0; i < 8; i++) key.append(String.format("%02x", bytes[i]));
                return key.toString();
            }
        } catch (java.net.UnknownHostException exception) {
            // Fall through: keep the raw value rather than merging unrelated clients.
        }
        return address;
    }

    private static long seconds(long nanos) {
        return Math.max(1, (nanos + 999_999_999L) / 1_000_000_000L);
    }

    private static class Client {
        int attempts;
        long lastAttempt;
        long blockedAt;
        long delay;
        boolean cooling;
    }
}
