package com.example.quickdrop.controller;

import com.example.quickdrop.events.FileEventService;
import com.example.quickdrop.thumbnails.ThumbnailService;
import com.example.quickdrop.config.TransferLimits;
import com.example.quickdrop.presentation.DisplayFormats;
import com.example.quickdrop.network.PublicUrlService;
import com.example.quickdrop.receive.ReceiveLinkService;
import com.example.quickdrop.share.ShareLinkService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static com.example.quickdrop.controller.TransferResponses.*;

@Controller
public class HomeController {
    private final ShareLinkService shareLinkService;
    private final ReceiveLinkService receiveLinkService;
    private final FileEventService fileEventService;
    private final PublicUrlService publicUrls;
    private final OwnerAccessService ownerAccessService;
    private final OwnerPinService ownerPinService;
    private final TransferLimits limits;
    private final LoginThrottle loginThrottle;

    public HomeController(ShareLinkService shareLinkService, ReceiveLinkService receiveLinkService, FileEventService fileEventService, PublicUrlService publicUrls, OwnerAccessService ownerAccessService, OwnerPinService ownerPinService, TransferLimits limits, LoginThrottle loginThrottle) {
        this.loginThrottle = loginThrottle;
        this.shareLinkService = shareLinkService;
        this.receiveLinkService = receiveLinkService;
        this.fileEventService = fileEventService;
        this.publicUrls = publicUrls;
        this.ownerAccessService = ownerAccessService;
        this.ownerPinService = ownerPinService;
        this.limits = limits;
    }

    @GetMapping("/")
    public String home(
            Model model,
            HttpServletRequest request
    ) throws IOException {
        if (ownerAccessService.isLocalRequest(request)
                && !ownerPinService.isConfigured()) {
            return "redirect:/owner/setup";
        }

        FilesSnapshot snapshot = createFilesSnapshot();
        String shareBaseUrl = publicUrls.currentBaseUrl();
        ReceiveLinkService.LinkDetails receivingSession =
                receiveLinkService.findCurrentActive().orElse(null);
        String senderUrl = receivingSession == null || shareBaseUrl == null
                ? null
                : shareBaseUrl + "/receive/" + receivingSession.token();

        model.addAttribute("files", snapshot.files());
        model.addAttribute("storageLabel", snapshot.storageLabel());
        model.addAttribute("storagePercent", snapshot.storagePercent());
        model.addAttribute("shareBaseUrl", shareBaseUrl);
        model.addAttribute("senderUrl", senderUrl);
        model.addAttribute("receivingActive", receivingSession != null);
        model.addAttribute(
                "receivingExpirationLabel",
                receivingSession == null
                        ? null
                        : DisplayFormats.expiration(receivingSession.expiresAt())
        );
        model.addAttribute(
                "remoteOwnerSession",
                ownerAccessService.isRemoteAuthenticated(request)
        );
        model.addAttribute(
                "localOwner",
                ownerAccessService.isLocalRequest(request)
        );
        // Only the host can act on a lockout, so only the host sees it.
        model.addAttribute(
                "remoteSignInLocked",
                ownerAccessService.isLocalRequest(request) && loginThrottle.isLocked()
        );

        return "index";
    }

    @GetMapping(value = "/events/files",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter fileEvents(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return fileEventService.subscribe(ownerAccessService.liveAccess(request));
    }

    @GetMapping("/api/files")
    public ResponseEntity<FilesSnapshot> filesSnapshot()
            throws IOException {
        return ResponseEntity.ok(createFilesSnapshot());
    }

    private FilesSnapshot createFilesSnapshot() {
        ShareLinkService.StorageSnapshot snapshot = shareLinkService.snapshot();
        List<FileView> files = snapshot.files().stream()
                .map(file -> new FileView(file.filename(), file.token(), DisplayFormats.expiration(file.expiresAt()), file.expiresAt(), file.sizeBytes(), DisplayFormats.size(file.sizeBytes()),
                        file.uploadedAt(), DisplayFormats.uploaded(file.uploadedAt()),
                        ThumbnailService.supports(file.filename()) ? "/files/" + file.token() + "/thumbnail" : null,
                        ThumbnailService.typeLabel(file.filename())))
                .toList();
        long quota = limits.storageQuota().toBytes();
        return new FilesSnapshot(files, DisplayFormats.storage(snapshot.usedBytes(), quota),
                DisplayFormats.storagePercent(snapshot.usedBytes(), quota));
    }
}
