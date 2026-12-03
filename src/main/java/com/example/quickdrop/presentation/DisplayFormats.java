package com.example.quickdrop.presentation;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class DisplayFormats {
    private static final DateTimeFormatter EXPIRATION = DateTimeFormatter
            .ofPattern("MMM d, yyyy 'at' h:mm:ss a z (XXX)", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    private static final DateTimeFormatter UPLOADED = DateTimeFormatter
            .ofPattern("MMM d, yyyy 'at' h:mm a", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    private DisplayFormats() { }

    private static final DateTimeFormatter SENT = DateTimeFormatter
            .ofPattern("MMM d 'at' h:mm a", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    public static String sent(Instant sentAt) {
        return sentAt == null ? "" : "Sent " + SENT.format(sentAt);
    }

    /** When something in the transfer history happened, e.g. "Dec 3 at 1:15 PM". */
    public static String happened(Instant at) {
        return at == null ? "" : SENT.format(at);
    }

    public static String uploaded(Instant uploadedAt) {
        return uploadedAt == null ? "" : "Uploaded " + UPLOADED.format(uploadedAt);
    }

    public static String expiration(Instant expiresAt) {
        return expiresAt == null ? "Never expires" : "Expires " + EXPIRATION.format(expiresAt);
    }

    public static String size(long bytes) {
        String[] units = {"B", "KB", "MB", "GB", "TB", "PB", "EB"};
        double value = bytes;
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) { value /= 1024; unit++; }
        return String.format(Locale.ENGLISH, value == Math.floor(value) ? "%.0f %s" : "%.2f %s", value, units[unit]);
    }

    /** Whole percent of the quota in use, for the storage bar (0–100). */
    public static int storagePercent(long used, long quota) {
        if (quota <= 0) return 0;
        return (int) Math.max(0, Math.min(100, Math.round(used * 100.0 / quota)));
    }

    public static String storage(long used, long quota) {
        return size(used) + " of " + size(quota) + " used";
    }
}
