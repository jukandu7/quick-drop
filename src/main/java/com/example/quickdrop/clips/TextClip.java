package com.example.quickdrop.clips;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

/** A short piece of text or a link sent between the owner's devices. */
@Entity
@Table(name = "text_clips")
public class TextClip {
    @Id
    private String id;

    @Lob
    @Column(nullable = false)
    private String text;

    @Column(nullable = false)
    private Instant createdAt;

    protected TextClip() {
    }

    public TextClip(String id, String text, Instant createdAt) {
        this.id = id;
        this.text = text;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }

    public String getText() { return text; }

    public Instant getCreatedAt() { return createdAt; }
}
