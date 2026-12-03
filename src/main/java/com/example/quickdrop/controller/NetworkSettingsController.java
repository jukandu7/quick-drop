package com.example.quickdrop.controller;

import com.example.quickdrop.network.NetworkAddressService;
import com.example.quickdrop.network.PublicUrlService;
import com.example.quickdrop.tls.BuiltInHttpsService;
import com.example.quickdrop.tls.PhoneSetupServer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class NetworkSettingsController {
    private final NetworkAddressService network;
    private final PublicUrlService urls;
    private final BuiltInHttpsService https;
    private final OwnerAccessService access;

    public NetworkSettingsController(NetworkAddressService network, PublicUrlService urls,
                                     BuiltInHttpsService https, OwnerAccessService access) {
        this.network = network;
        this.urls = urls;
        this.https = https;
        this.access = access;
    }

    @GetMapping("/owner/network")
    public String settings(Model model, HttpServletRequest request) {
        var choices = network.availableAddresses();
        String selected = network.selectedAddress();
        model.addAttribute("addresses", choices);
        model.addAttribute("selectedAddress", selected);
        model.addAttribute("selectionMissing", !selected.isBlank()
                && choices.stream().noneMatch(a -> a.address().equals(selected)));
        model.addAttribute("publicOverride", urls.hasPublicOverride());
        model.addAttribute("currentUrl", urls.currentBaseUrl());
        addHttps(model, request);
        return "network-settings";
    }

    private void addHttps(Model model, HttpServletRequest request) {
        model.addAttribute("httpsSecure", request.isSecure());
        model.addAttribute("httpsActive", https.active());
        model.addAttribute("httpsManual", https.manualTls());
        model.addAttribute("httpsSwitchedOn", https.switchedOn());
        model.addAttribute("httpsHost", access.isLocalRequest(request));
        model.addAttribute("httpsWindows", BuiltInHttpsService.windowsHost());
        model.addAttribute("httpsFingerprint", https.fingerprint().orElse(null));
        String address = network.findLocalIpv4Address();
        // Phones open this plain-HTTP page first, because they cannot open HTTPS until they trust the certificate.
        model.addAttribute("phoneSetupUrl", https.active() && address != null && !address.isBlank()
                ? "http://" + address + ":" + https.setupPort() + PhoneSetupServer.SETUP_PATH : null);
    }

    @PostMapping("/owner/network")
    public String select(@RequestParam String address, Model model, HttpServletRequest request,
                         HttpServletResponse response) {
        try {
            if (urls.hasPublicOverride())
                throw new IllegalArgumentException("A configured public base URL is active. Change that setting and restart to use an adapter address.");
            network.selectAddress(address);
            model.addAttribute("notice", "Address updated. Newly generated links and QR codes will use it.");
        } catch (IllegalArgumentException exception) {
            response.setStatus(400);
            model.addAttribute("error", exception.getMessage());
        }
        return settings(model, request);
    }
}
