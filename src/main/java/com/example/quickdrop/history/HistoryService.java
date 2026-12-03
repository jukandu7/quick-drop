package com.example.quickdrop.history;

import com.example.quickdrop.controller.DeviceNames;
import com.example.quickdrop.events.FileEventService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Keeps a short log of what moved through Quick Drop and which device did it.
 *
 * Recording never gets in the way of a transfer: if saving fails, the transfer still succeeds.
 */
@Service
public class HistoryService {
    static final int KEEP = 200;
    static final int SUBJECT_LENGTH = 120;
    // Video players and retries fetch the same file several times in a row; log that once.
    static final Duration REPEAT_WINDOW = Duration.ofMinutes(2);
    private static final Logger log = LoggerFactory.getLogger(HistoryService.class);

    private final HistoryRepository repository;
    private final FileEventService events;
    private final Clock clock;

    @Autowired
    public HistoryService(HistoryRepository repository, FileEventService events) {
        this(repository, events, Clock.systemUTC());
    }

    HistoryService(HistoryRepository repository, FileEventService events, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
    }

    public void record(HistoryEntry.Kind kind, String subject, Long bytes, HttpServletRequest request) {
        record(kind, subject, bytes, DeviceNames.of(request));
    }

    public void record(HistoryEntry.Kind kind, String subject, Long bytes, String device) {
        try {
            String shortSubject = shorten(subject);
            String deviceName = device == null || device.isBlank() ? "A device" : shorten(device, 40);
            Instant now = Instant.now(clock);
            var latest = repository.findFirstByOrderByIdDesc();
            if (latest.isPresent() && repeats(latest.get(), kind, shortSubject, deviceName, now)) return;
            HistoryEntry saved = repository.save(new HistoryEntry(now, kind, shortSubject, bytes, deviceName));
            if (saved.getId() != null && saved.getId() > KEEP) repository.deleteOlderThan(saved.getId() - KEEP + 1);
            events.historyChanged();
        } catch (RuntimeException exception) {
            log.warn("Could not add to the transfer history", exception);
        }
    }

    public List<HistoryEntry> recent() {
        return repository.findTop50ByOrderByIdDesc();
    }

    public void clear() {
        repository.deleteAllInBatch();
        events.historyChanged();
    }

    private static boolean repeats(HistoryEntry latest, HistoryEntry.Kind kind, String subject, String device,
                                   Instant now) {
        return latest.getKind() == kind && Objects.equals(latest.getSubject(), subject)
                && latest.getDevice().equals(device)
                && Duration.between(latest.getOccurredAt(), now).compareTo(REPEAT_WINDOW) < 0;
    }

    /** First line only, cut to a readable length: history shows a preview, never whole texts. */
    static String shorten(String subject) {
        return shorten(subject, SUBJECT_LENGTH);
    }

    private static String shorten(String value, int limit) {
        if (value == null) return null;
        String line = value.strip().lines().findFirst().orElse("").strip();
        if (line.codePointCount(0, line.length()) <= limit) return line;
        return line.substring(0, line.offsetByCodePoints(0, limit - 1)) + "…";
    }
}
