package com.example.quickdrop.controller;

import com.example.quickdrop.network.PublicUrlService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;

@Controller
public class PairingController {
    private final PairingService pairing;
    private final OwnerAccessService ownerAccess;
    private final PublicUrlService publicUrls;

    public PairingController(PairingService pairing, OwnerAccessService ownerAccess, PublicUrlService publicUrls) {
        this.pairing = pairing;
        this.ownerAccess = ownerAccess;
        this.publicUrls = publicUrls;
    }

    /** The host dashboard asks for the current code to put in its QR code. */
    @PostMapping("/owner/pairing")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> currentPairing(HttpServletRequest request) {
        // Only the computer running Quick Drop may hand out pairing codes.
        if (!ownerAccess.isLocalRequest(request)) {
            return noStore(HttpStatus.FORBIDDEN, Map.of("message", "Pairing codes are only shown on the host computer."));
        }
        String baseUrl = publicUrls.currentBaseUrl();
        if (baseUrl == null) {
            return noStore(HttpStatus.SERVICE_UNAVAILABLE, Map.of("message", "No network address is available."));
        }
        return pairing.current()
                .map(code -> noStore(HttpStatus.OK, Map.<String, Object>of(
                        "url", baseUrl + "/pair/" + code.token(),
                        "expiresAt", code.expiresAt().toString())))
                .orElseGet(() -> noStore(HttpStatus.CONFLICT,
                        Map.of("message", "Set an owner PIN before pairing devices.")));
    }

    /** Opening the link only shows a confirm button, so link previewers cannot use the code up. */
    @GetMapping("/pair/{token}")
    public String confirmPage(@PathVariable String token, HttpServletResponse response, Model model) {
        response.setHeader("Cache-Control", "no-store");
        boolean valid = pairing.isValid(token);
        if (!valid) response.setStatus(HttpStatus.GONE.value());
        model.addAttribute("valid", valid);
        model.addAttribute("token", token);
        return "pair";
    }

    @PostMapping("/pair/{token}")
    public String pair(@PathVariable String token, HttpServletRequest request, HttpServletResponse response,
                       Model model, RedirectAttributes redirectAttributes) {
        response.setHeader("Cache-Control", "no-store");
        if (!pairing.consume(token)) {
            response.setStatus(HttpStatus.GONE.value());
            model.addAttribute("valid", false);
            model.addAttribute("token", token);
            return "pair";
        }
        ownerAccess.authenticate(request);
        redirectAttributes.addFlashAttribute("pinNotice", "This device is connected to Quick Drop.");
        return "redirect:/";
    }

    private static ResponseEntity<Map<String, Object>> noStore(HttpStatus status, Map<String, Object> body) {
        return ResponseEntity.status(status).header("Cache-Control", "no-store").body(body);
    }
}
