package com.example.quickdrop.appearance;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Every page shows the owner's computer name and accent colour. */
@ControllerAdvice
public class AppearanceModelAdvice {
    private final AppearanceService appearance;

    public AppearanceModelAdvice(AppearanceService appearance) { this.appearance = appearance; }

    @ModelAttribute("hostName")
    public String hostName() { return appearance.hostName(); }

    @ModelAttribute("accent")
    public String accent() { return appearance.accent(); }
}
