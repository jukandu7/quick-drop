package com.example.quickdrop.controller;

import com.example.quickdrop.history.HistoryEntry;
import com.example.quickdrop.history.HistoryService;
import com.example.quickdrop.share.ShareLinkService;
import com.example.quickdrop.share.ShareLinkService.FileReference;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.example.quickdrop.controller.TransferResponses.*;

@Controller
public class DownloadController {
    private final ShareLinkService shareLinkService;

    private HistoryService history;

    public DownloadController(ShareLinkService shareLinkService) {
        this.shareLinkService = shareLinkService;
    }

    // Optional so tests can build this controller without the history.
    @Autowired(required = false)
    void setHistory(HistoryService history) {
        this.history = history;
    }

    /** Logs a download by someone with a share link. Players fetching later parts of a video are not new downloads. */
    private void recordShareDownload(String subject, Long bytes, HttpServletRequest request) {
        if (history == null) return;
        String range = request.getHeader(HttpHeaders.RANGE);
        if (range != null && !range.replace(" ", "").startsWith("bytes=0-")) return;
        history.record(HistoryEntry.Kind.DOWNLOADED, subject, bytes, request);
    }

    @GetMapping("/download")
    public ResponseEntity<Resource> download(
            @RequestParam("filename") String filename
    ) throws IOException {

        FileReference file = shareLinkService.findByFilename(filename)
                .orElse(null);
        return file == null ? ResponseEntity.notFound().build() : createDownloadResponse(file);
    }

    @PostMapping(value = "/download/selected",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public void downloadSelected(
            @RequestParam(name = "tokens", required = false) List<String> tokens,
            HttpServletResponse response
    ) throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        if (tokens == null || tokens.isEmpty()
                || tokens.stream().anyMatch(token -> token == null || token.isBlank())) {
            downloadError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Select at least one file to download.");
            return;
        }

        List<FileReference> files = new ArrayList<>();
        for (String token : new LinkedHashSet<>(tokens)) {
            FileReference file = shareLinkService.findFile(token).orElse(null);
            Path filePath = file == null ? null : file.path();
            if (filePath == null || !filePath.normalize().startsWith(shareLinkService.storageDirectory())
                    || !file.filename().equals(Path.of(file.filename()).getFileName().toString())
                    || !Files.isRegularFile(filePath)) {
                downloadError(response, HttpServletResponse.SC_CONFLICT,
                        "A selected file expired or is no longer available. "
                                + "Refresh the file list and try again.");
                return;
            }
            files.add(file);
        }

        boolean singleFile = files.size() == 1;
        String downloadName = singleFile ? files.getFirst().filename() : "quick-drop-files.zip";
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition
                .attachment()
                .filename(downloadName, StandardCharsets.UTF_8)
                .build().toString());

        // Stream directly to the browser without buffering or an async timeout.
        if (singleFile) {
            Path filePath = files.getFirst().path();
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            response.setContentLengthLong(Files.size(filePath));
            Files.copy(filePath, response.getOutputStream());
        } else {
            response.setContentType("application/zip");
            writeZip(response.getOutputStream(), files, true);
        }
    }

    private void downloadError(
            HttpServletResponse response,
            int status,
            String message
    ) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.TEXT_PLAIN_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(message);
    }

    @GetMapping("/share/{token}")
    public ResponseEntity<Resource> downloadSharedFile(
            @PathVariable String token,
            HttpServletRequest request
    ) throws IOException {

        FileReference file = shareLinkService.findFile(token)
                .orElse(null);

        if (file == null) return ResponseEntity.notFound().build();
        ResponseEntity<Resource> response = createDownloadResponse(file);
        if (response.getStatusCode().is2xxSuccessful()) {
            Long bytes = null;
            try {
                bytes = Files.size(file.path());
            } catch (IOException | RuntimeException sizeUnknown) {
                // The history still notes the download without a size.
            }
            recordShareDownload(file.filename(), bytes, request);
        }
        return response;
    }

    @GetMapping("/share/bundle/{token}")
    public ResponseEntity<StreamingResponseBody> downloadShareBundle(
            @PathVariable String token,
            HttpServletRequest request
    ) {
        List<FileReference> files = shareLinkService
                .findBundleFiles(token);

        if (files.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        recordShareDownload(files.size() == 1 ? files.get(0).filename()
                : files.size() + " files as a ZIP", null, request);

        StreamingResponseBody zipBody = outputStream ->
                // A share recipient's in-flight bundle skips a file replaced or revoked
                // mid-download: it must never receive the new, possibly private bytes.
                writeZip(outputStream, files, false);

        String disposition = ContentDisposition
                .attachment()
                .filename("quick-drop-files.zip")
                .build()
                .toString();

        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .header(HttpHeaders.CONTENT_TYPE, "application/zip")
                .body(zipBody);
    }

    private ResponseEntity<Resource> createDownloadResponse(
            FileReference file
    ) throws IOException {

        String safeFilename;

        try {
            safeFilename = Path.of(file.filename())
                    .getFileName()
                    .toString();
        } catch (RuntimeException exception) {
            return ResponseEntity.badRequest().build();
        }

        Path filePath = file.path().normalize();

        if (!filePath.startsWith(shareLinkService.storageDirectory())
                || !Files.isRegularFile(filePath)) {
            return ResponseEntity.notFound().build();
        }

        Resource resource = new UrlResource(filePath.toUri());
        String disposition = ContentDisposition
                .attachment()
                .filename(safeFilename, StandardCharsets.UTF_8)
                .build()
                .toString();

        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(Files.size(filePath))
                .body(resource);
    }

    /**
     * The owner's selected download requires every file; a share bundle skips
     * files that were replaced or removed after the download began.
     */
    private void writeZip(OutputStream outputStream, List<FileReference> files,
                          boolean requireAllFiles) throws IOException {
        Set<String> usedNames = new HashSet<>();
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(outputStream)) {
            for (FileReference file : files) {
                Path filePath = file.path().normalize();

                if (!filePath.startsWith(shareLinkService.storageDirectory())
                        || !Files.isRegularFile(filePath)) {
                    if (requireAllFiles) {
                        throw new IOException("A selected file became unavailable.");
                    }
                    continue;
                }

                zipOutputStream.putNextEntry(new ZipEntry(uniqueEntryName(file.filename(), usedNames)));
                Files.copy(filePath, zipOutputStream);
                zipOutputStream.closeEntry();
            }
        }
    }

    /**
     * Filenames come from uploaders. Separators would let an unzip tool on the
     * recipient's machine write outside its folder, so flatten them.
     */
    static String uniqueEntryName(String filename, Set<String> usedNames) {
        String safe = filename.replaceAll("[\\\\/]", "_");
        if (safe.isBlank() || safe.equals(".") || safe.equals("..")) safe = "file";
        String candidate = safe;
        int dot = safe.lastIndexOf('.');
        String base = dot > 0 ? safe.substring(0, dot) : safe;
        String extension = dot > 0 ? safe.substring(dot) : "";
        for (int i = 1; !usedNames.add(candidate.toLowerCase(java.util.Locale.ROOT)); i++) {
            candidate = base + " (" + i + ")" + extension;
        }
        return candidate;
    }

}
