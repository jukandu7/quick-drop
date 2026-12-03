package com.example.quickdrop.controller;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Locale;

/** A rough, friendly device name from the browser's User-Agent, for alerts and the transfer history. */
public final class DeviceNames {
    /** Stored for the computer running Quick Drop; shown with its Appearance name, since "this computer" reads wrong on a phone. */
    public static final String HOST = "This computer";

    private DeviceNames() { }

    /** "This computer" for the host itself, otherwise a name from the browser. */
    public static String of(HttpServletRequest request) {
        if (OwnerAccessService.isLocal(request)) return HOST;
        return describe(request.getHeader("User-Agent"));
    }

    public static String describe(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) return "A device";
        String agent = userAgent.toLowerCase(Locale.ROOT);
        if (agent.contains("iphone")) return "An iPhone";
        if (agent.contains("ipad")) return "An iPad";
        if (agent.contains("android")) return agent.contains("mobile") ? "An Android phone" : "An Android tablet";
        if (agent.contains("cros")) return "A Chromebook";
        if (agent.contains("windows")) return "A Windows PC";
        // iPads can report themselves as Macs; touch support is not visible here, so say Mac.
        if (agent.contains("macintosh") || agent.contains("mac os")) return "A Mac";
        if (agent.contains("linux")) return "A Linux computer";
        return "A device";
    }
}
