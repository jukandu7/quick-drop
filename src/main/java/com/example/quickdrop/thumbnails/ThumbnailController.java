package com.example.quickdrop.thumbnails;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/** Owner-only: OwnerAccessFilter protects every route that is not explicitly public. */
@RestController
public class ThumbnailController {
    private final ThumbnailService thumbnails;

    public ThumbnailController(ThumbnailService thumbnails) {
        this.thumbnails = thumbnails;
    }

    @GetMapping("/files/{token}/thumbnail")
    public ResponseEntity<byte[]> thumbnail(@PathVariable String token) throws InterruptedException {
        // A token always refers to the same bytes (replacing a file issues a new token), so browsers may keep it.
        return thumbnails.thumbnail(token)
                .map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
