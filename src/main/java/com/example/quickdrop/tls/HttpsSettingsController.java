package com.example.quickdrop.tls;

import com.example.quickdrop.controller.OwnerAccessService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;

/** Owner-only: OwnerAccessFilter protects every route that is not explicitly public. */
@Controller
public class HttpsSettingsController {
    private final BuiltInHttpsService https;
    private final OwnerAccessService access;

    public HttpsSettingsController(BuiltInHttpsService https, OwnerAccessService access) {
        this.https = https;
        this.access = access;
    }

    @PostMapping("/owner/https")
    public String switchHttps(@RequestParam boolean enabled, HttpServletRequest request,
                              RedirectAttributes redirect) {
        // Only the host computer can restart Quick Drop, so only it may change how Quick Drop starts.
        requireHost(request);
        if (https.manualTls()) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "HTTPS is set up with your own certificate.");
        try {
            https.switchTo(enabled);
            redirect.addFlashAttribute("notice", enabled
                    ? "HTTPS turns on the next time Quick Drop starts. Trust the certificate on this computer first, then restart Quick Drop."
                    : "HTTPS turns off the next time Quick Drop starts. Restart Quick Drop to switch back to HTTP.");
        } catch (IOException | RuntimeException exception) {
            redirect.addFlashAttribute("error", "Quick Drop could not make its certificate. Check that Java's keytool is available, then try again.");
        }
        return "redirect:/owner/network#https";
    }

    @PostMapping("/owner/https/trust-this-computer")
    public String trustThisComputer(HttpServletRequest request, RedirectAttributes redirect) {
        requireHost(request);
        boolean trusted;
        try {
            trusted = https.trustOnThisComputer();
        } catch (IOException exception) {
            trusted = false;
        }
        redirect.addFlashAttribute(trusted ? "notice" : "error", trusted
                ? "This computer now trusts Quick Drop's certificate."
                : "The certificate was not added. Approve the Windows prompt, or download the certificate and open it to install it.");
        return "redirect:/owner/network#https";
    }

    /** The authority certificate, so any signed-in device or this computer can install it by hand. */
    @GetMapping("/owner/https/certificate")
    public ResponseEntity<byte[]> certificate() {
        return https.certificate()
                .map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType("application/x-x509-ca-cert"))
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename("quickdrop-ca.crt").build().toString())
                        .header(HttpHeaders.CACHE_CONTROL, "no-store")
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private void requireHost(HttpServletRequest request) {
        if (!access.isLocalRequest(request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Change HTTPS from the host computer.");
        }
    }
}
