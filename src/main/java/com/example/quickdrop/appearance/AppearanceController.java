package com.example.quickdrop.appearance;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class AppearanceController {
    private final AppearanceService appearance;

    public AppearanceController(AppearanceService appearance) { this.appearance = appearance; }

    @GetMapping("/owner/appearance")
    public String settings(@RequestParam(required = false) String saved, Model model) {
        model.addAttribute("accents", AppearanceService.ACCENTS);
        model.addAttribute("maxNameLength", AppearanceService.MAX_NAME_LENGTH);
        if (saved != null) model.addAttribute("notice", "Saved. Other open pages pick it up when they reload.");
        return "appearance-settings";
    }

    @PostMapping("/owner/appearance")
    public String save(@RequestParam(defaultValue = "") String name,
                       @RequestParam(defaultValue = "") String accent,
                       Model model, HttpServletResponse response) {
        try {
            appearance.update(name, accent);
        } catch (IllegalArgumentException exception) {
            response.setStatus(400);
            model.addAttribute("error", exception.getMessage());
            model.addAttribute("nameInput", name);
            return settings(null, model);
        }
        // Redirect so this page and its header render with the new values.
        return "redirect:/owner/appearance?saved";
    }
}
