package com.example.quickdrop.share;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "shared_files")
public class SharedFile {

    @Id
    private String token;

    @Column(nullable = false, unique = true)
    private String filename;

    private Instant expiresAt;
    // Null identifies files stored by older versions directly under uploads/.
    private String storageKey;
    // Null for files uploaded before this was recorded; listings fall back to
    // the stored file's modification time.
    private Instant uploadedAt;

    protected SharedFile() {
    }

    public SharedFile(String token, String filename, Instant expiresAt) {
        this.token = token;
        this.filename = filename;
        this.expiresAt = expiresAt;
    }

    public String getToken() {
        return token;
    }

    public String getFilename() {
        return filename;
    }

    public String getStorageKey() { return storageKey; }

    public void setStorageKey(String storageKey) { this.storageKey = storageKey; }

    public Instant getUploadedAt() { return uploadedAt; }

    public void setUploadedAt(Instant uploadedAt) { this.uploadedAt = uploadedAt; }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }
}
