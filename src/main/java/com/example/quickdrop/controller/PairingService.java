package com.example.quickdrop.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * One-time codes that let a phone become an owner device by scanning the QR
 * code on the host computer, without typing the PIN.
 *
 * Only one code exists at a time. It works once, expires after two minutes,
 * and stops working if the owner PIN changes, because it is tied to the PIN
 * version that was current when it was issued.
 */
@Service
public class PairingService {
    static final Duration LIFETIME = Duration.ofMinutes(2);
    // Hand out a fresh code before the old one is about to run out mid-scan.
    static final Duration RENEW_BEFORE = Duration.ofSeconds(40);

    private final OwnerPinService pins;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private String token;
    private String pinVersion;
    private Instant expiresAt;

    // Spring needs to be told which constructor to use when a class has more than one.
    @Autowired
    public PairingService(OwnerPinService pins) {
        this(pins, Clock.systemUTC());
    }

    PairingService(OwnerPinService pins, Clock clock) {
        this.pins = pins;
        this.clock = clock;
    }

    /** The current code, issuing a new one if there is none or it is nearly expired. Empty without a PIN. */
    public synchronized Optional<Pairing> current() {
        String version = pins.authenticationVersion();
        if (version.isEmpty()) {
            clear();
            return Optional.empty();
        }
        Instant now = clock.instant();
        if (token == null || !version.equals(pinVersion) || !now.isBefore(expiresAt.minus(RENEW_BEFORE))) {
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            pinVersion = version;
            expiresAt = now.plus(LIFETIME);
        }
        return Optional.of(new Pairing(token, expiresAt));
    }

    /** Whether the code would be accepted right now. Does not use it up. */
    public synchronized boolean isValid(String candidate) {
        return token != null && candidate != null
                && clock.instant().isBefore(expiresAt)
                && pinVersion.equals(pins.authenticationVersion())
                && MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                                         candidate.getBytes(StandardCharsets.UTF_8));
    }

    /** Uses the code up. Returns true only for the first caller with a valid code. */
    public synchronized boolean consume(String candidate) {
        if (!isValid(candidate)) return false;
        clear();
        return true;
    }

    private void clear() {
        token = null;
        pinVersion = null;
        expiresAt = null;
    }

    public record Pairing(String token, Instant expiresAt) { }
}
