package com.example.quickdrop.tls;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Lets the dashboard point new phones to the one-time HTTPS setup. */
@ControllerAdvice
public class BuiltInHttpsModelAdvice {
    private final BuiltInHttpsService https;

    public BuiltInHttpsModelAdvice(BuiltInHttpsService https) { this.https = https; }

    @ModelAttribute("builtInHttpsActive")
    public boolean builtInHttpsActive() { return https.active(); }
}
