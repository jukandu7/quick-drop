package com.example.quickdrop.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;

@Controller
@RequestMapping("/owner")
public class OwnerController {

    static final String LOCKED_MESSAGE = "Remote sign-in is locked after too many wrong PINs. "
            + "Unlock it from Quick Drop on the host computer.";

    private final OwnerAccessService ownerAccessService;
    private final OwnerPinService ownerPinService;
    private final LoginThrottle loginThrottle;

    public OwnerController(
            OwnerAccessService ownerAccessService,
            OwnerPinService ownerPinService,
            LoginThrottle loginThrottle
    ) {
        this.ownerAccessService = ownerAccessService;
        this.ownerPinService = ownerPinService;
        this.loginThrottle = loginThrottle;
    }

    @GetMapping("/setup")
    public String setupPage(
            HttpServletRequest request,
            HttpServletResponse response,
            Model model
    ) {
        boolean localRequest = ownerAccessService.isLocalRequest(request);

        if (!localRequest) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        }

        model.addAttribute("localRequest", localRequest);
        model.addAttribute("configured", ownerPinService.isConfigured());
        return "owner-setup";
    }

    @PostMapping("/setup")
    public String setup(
            @RequestParam String pin,
            @RequestParam String confirmPin,
            @RequestParam(required = false) String currentPin,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes
    ) throws IOException {
        boolean configured = ownerPinService.isConfigured();
        model.addAttribute("configured", configured);

        if (!ownerAccessService.isLocalRequest(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            model.addAttribute("localRequest", false);
            return "owner-setup";
        }

        model.addAttribute("localRequest", true);

        if (!pin.equals(confirmPin)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("error", "The two PIN entries do not match.");
            return "owner-setup";
        }

        boolean reserved = false;
        if (configured) {
            long retryAfter = loginThrottle.acquire(LoginThrottle.clientKey(request.getRemoteAddr()));
            if (retryAfter > 0) {
                response.setStatus(429);
                response.setHeader("Retry-After", Long.toString(retryAfter));
                model.addAttribute("error", "Too many PIN attempts. Try again in " + retryAfter + " seconds.");
                return "owner-setup";
            }
            reserved = true;
        }
        try {
            ownerPinService.updatePin(pin, currentPin);
        } catch (OwnerPinService.InvalidCurrentPinException exception) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            model.addAttribute("error", exception.getMessage());
            return "owner-setup";
        } catch (IllegalArgumentException exception) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("error", exception.getMessage());
            return "owner-setup";
        } finally {
            if (reserved) loginThrottle.complete();
        }

        // A new PIN makes any guesses so far worthless, so remote sign-in reopens.
        loginThrottle.unlock();
        redirectAttributes.addFlashAttribute(
                "pinNotice",
                configured
                        ? "Owner PIN changed successfully. Other devices will need to unlock with the new PIN."
                        : "Owner PIN created successfully."
        );
        return "redirect:/";
    }

    @GetMapping("/login")
    public String loginPage(
            HttpServletRequest request,
            Model model
    ) {
        if (ownerAccessService.isLocalRequest(request)
                || ownerAccessService.isRemoteAuthenticated(request)) {
            return "redirect:/";
        }

        model.addAttribute(
                "setupRequired",
                !ownerPinService.isConfigured()
        );
        if (loginThrottle.isLocked()) {
            model.addAttribute("error", LOCKED_MESSAGE);
        }
        return "owner-login";
    }

    @PostMapping("/login")
    public String login(
            @RequestParam String pin,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model
    ) {
        if (!ownerPinService.isConfigured()) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            model.addAttribute("setupRequired", true);
            return "owner-login";
        }

        model.addAttribute("setupRequired", false);

        response.setHeader("Cache-Control", "no-store");
        if (loginThrottle.isLocked()) {
            response.setStatus(HttpStatus.LOCKED.value());
            model.addAttribute("error", LOCKED_MESSAGE);
            return "owner-login";
        }

        // Use the socket peer, never untrusted forwarded-IP headers.
        long retryAfter = loginThrottle.acquire(LoginThrottle.clientKey(request.getRemoteAddr()));
        if (retryAfter > 0) {
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(retryAfter));
            model.addAttribute("error", "Too many PIN attempts. Try again in "
                    + retryAfter + " seconds.");
            return "owner-login";
        }

        boolean matches;
        try {
            matches = OwnerPinService.isValidFormat(pin) && ownerAccessService.matchesPin(pin);
        } finally {
            loginThrottle.complete();
        }
        if (!matches) {
            loginThrottle.recordFailure();
            if (loginThrottle.isLocked()) {
                response.setStatus(HttpStatus.LOCKED.value());
                model.addAttribute("error", LOCKED_MESSAGE);
                return "owner-login";
            }
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            model.addAttribute("error", "That owner PIN is incorrect.");
            return "owner-login";
        }

        loginThrottle.recordSuccess();
        ownerAccessService.authenticate(request);
        return "redirect:/";
    }

    @PostMapping("/unlock")
    public String unlockRemoteSignIn(
            HttpServletRequest request,
            RedirectAttributes redirectAttributes
    ) {
        // Only someone at the host computer may reopen remote sign-in.
        if (!ownerAccessService.isLocalRequest(request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Unlock remote sign-in from the host computer.");
        }
        loginThrottle.unlock();
        redirectAttributes.addFlashAttribute("pinNotice",
                "Remote sign-in unlocked. Other devices can enter the owner PIN again.");
        return "redirect:/";
    }

    @PostMapping("/sign-out-others")
    public String signOutOtherDevices(
            HttpServletRequest request,
            RedirectAttributes redirectAttributes
    ) {
        // The host computer never signs in, so this signs out every phone, tablet, and other computer.
        if (!ownerAccessService.isLocalRequest(request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Sign out other devices from the host computer.");
        }
        ownerPinService.signOutEverywhere();
        redirectAttributes.addFlashAttribute("pinNotice",
                "Other devices are signed out. They need the owner PIN or a new QR scan to get back in.");
        return "redirect:/";
    }

    @PostMapping("/logout")
    public String logout(HttpServletRequest request) {
        ownerAccessService.signOut(request);
        return "redirect:/owner/login";
    }
}
