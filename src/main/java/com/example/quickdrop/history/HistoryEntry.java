package com.example.quickdrop.history;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** One thing that happened: a file in or out, text sent, or a device signing in. */
@Entity
@Table(name = "transfer_history")
public class HistoryEntry {
    public enum Kind { UPLOADED, RECEIVED, DOWNLOADED, TEXT, SIGNED_IN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Kind kind;

    @Column(length = 255)
    private String subject;

    private Long bytes;

    @Column(nullable = false, length = 40)
    private String device;

    protected HistoryEntry() {
    }

    public HistoryEntry(Instant occurredAt, Kind kind, String subject, Long bytes, String device) {
        this.occurredAt = occurredAt;
        this.kind = kind;
        this.subject = subject;
        this.bytes = bytes;
        this.device = device;
    }

    public Long getId() { return id; }

    public Instant getOccurredAt() { return occurredAt; }

    public Kind getKind() { return kind; }

    public String getSubject() { return subject; }

    public Long getBytes() { return bytes; }

    public String getDevice() { return device; }
}
