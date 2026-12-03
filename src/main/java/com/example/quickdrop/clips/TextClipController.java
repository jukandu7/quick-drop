package com.example.quickdrop.clips;

import com.example.quickdrop.history.HistoryEntry;
import com.example.quickdrop.history.HistoryService;
import com.example.quickdrop.presentation.DisplayFormats;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Owner-only: OwnerAccessFilter protects every route that is not explicitly public. */
@RestController
@RequestMapping("/api/clips")
public class TextClipController {
    private final TextClipService clips;
    private final HistoryService history;

    public TextClipController(TextClipService clips, HistoryService history) {
        this.clips = clips;
        this.history = history;
    }

    @GetMapping
    public ResponseEntity<List<ClipView>> list() {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(clips.recent().stream().map(ClipView::of).toList());
    }

    @PostMapping
    public ResponseEntity<?> send(@RequestBody(required = false) SendRequest request,
                                  HttpServletRequest servletRequest) {
        try {
            TextClip clip = clips.add(request == null ? null : request.text());
            history.record(HistoryEntry.Kind.TEXT, historyLabel(clip.getText()), null, servletRequest);
            return ResponseEntity.status(HttpStatus.CREATED).body(ClipView.of(clip));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("message", invalid.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        return clips.delete(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    /** History never keeps the words themselves, so deleting a clip really removes it. */
    static String historyLabel(String text) {
        if (text.matches("https?://\\S+")) return "A link";
        int characters = text.codePointCount(0, text.length());
        return characters == 1 ? "1 character of text" : String.format("%,d characters of text", characters);
    }

    public record SendRequest(String text) { }

    public record ClipView(String id, String text, Instant createdAt, String createdLabel) {
        static ClipView of(TextClip clip) {
            return new ClipView(clip.getId(), clip.getText(), clip.getCreatedAt(),
                    DisplayFormats.sent(clip.getCreatedAt()));
        }
    }
}
