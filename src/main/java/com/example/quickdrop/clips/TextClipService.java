package com.example.quickdrop.clips;

import com.example.quickdrop.events.FileEventService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class TextClipService {
    static final int MAX_LENGTH = 10_000;
    static final int KEEP = 30;

    private final TextClipRepository repository;
    private final FileEventService events;
    private final Clock clock;

    @Autowired
    public TextClipService(TextClipRepository repository, FileEventService events) {
        this(repository, events, Clock.systemUTC());
    }

    TextClipService(TextClipRepository repository, FileEventService events, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TextClip> recent() {
        return repository.findAllByOrderByCreatedAtDesc();
    }

    /** Saves the text and keeps only the most recent clips. */
    @Transactional
    public TextClip add(String text) {
        String cleaned = text == null ? "" : text.strip();
        if (cleaned.isEmpty()) throw new IllegalArgumentException("Type or paste something to send.");
        if (cleaned.length() > MAX_LENGTH)
            throw new IllegalArgumentException("Text is too long. Send up to " + String.format("%,d", MAX_LENGTH) + " characters.");
        TextClip clip = repository.save(new TextClip(UUID.randomUUID().toString(), cleaned, Instant.now(clock)));
        List<TextClip> all = repository.findAllByOrderByCreatedAtDesc();
        if (all.size() > KEEP) repository.deleteAll(all.subList(KEEP, all.size()));
        events.clipsChangedAfterCommit();
        return clip;
    }

    @Transactional
    public boolean delete(String id) {
        if (id == null || !repository.existsById(id)) return false;
        repository.deleteById(id);
        events.clipsChangedAfterCommit();
        return true;
    }
}
