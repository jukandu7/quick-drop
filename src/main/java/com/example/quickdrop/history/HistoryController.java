package com.example.quickdrop.history;

import com.example.quickdrop.appearance.AppearanceService;
import com.example.quickdrop.controller.DeviceNames;
import com.example.quickdrop.presentation.DisplayFormats;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/** Owner-only: OwnerAccessFilter protects every route that is not explicitly public. */
@RestController
@RequestMapping("/api/history")
public class HistoryController {
    private final HistoryService history;
    private final AppearanceService appearance;

    public HistoryController(HistoryService history, AppearanceService appearance) {
        this.history = history;
        this.appearance = appearance;
    }

    @GetMapping
    public ResponseEntity<List<HistoryView>> list() {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(history.recent().stream().map(entry -> HistoryView.of(entry, appearance.hostName())).toList());
    }

    @DeleteMapping
    public ResponseEntity<Void> clear() {
        history.clear();
        return ResponseEntity.noContent().build();
    }

    public record HistoryView(String kind, String title, String detail, Instant at, String atLabel) {
        static HistoryView of(HistoryEntry entry, String hostName) {
            String device = entry.getDevice();
            // The same list is read on the computer and on phones, so name the computer instead of saying "this".
            String inSentence = DeviceNames.HOST.equals(device)
                    ? (hostName == null || hostName.isBlank() ? "the host computer" : hostName)
                    : device.isEmpty() ? device : Character.toLowerCase(device.charAt(0)) + device.substring(1);
            String size = entry.getBytes() == null ? "" : " · " + DisplayFormats.size(entry.getBytes());
            String subject = entry.getSubject() == null ? "" : entry.getSubject();
            return switch (entry.getKind()) {
                case UPLOADED -> new HistoryView("uploaded", subject, "Uploaded from " + inSentence + size,
                        entry.getOccurredAt(), DisplayFormats.happened(entry.getOccurredAt()));
                case RECEIVED -> new HistoryView("received", subject,
                        "Received through your upload link from " + inSentence + size,
                        entry.getOccurredAt(), DisplayFormats.happened(entry.getOccurredAt()));
                case DOWNLOADED -> new HistoryView("downloaded", subject,
                        "Downloaded with a share link on " + inSentence + size,
                        entry.getOccurredAt(), DisplayFormats.happened(entry.getOccurredAt()));
                case TEXT -> new HistoryView("text", subject, "Text sent from " + inSentence,
                        entry.getOccurredAt(), DisplayFormats.happened(entry.getOccurredAt()));
                case SIGNED_IN -> new HistoryView("signed-in", device + " signed in",
                        "Signed in as the owner", entry.getOccurredAt(), DisplayFormats.happened(entry.getOccurredAt()));
            };
        }
    }
}
