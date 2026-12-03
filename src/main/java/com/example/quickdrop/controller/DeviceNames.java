package com.example.quickdrop.controller;

import java.util.Locale;

/** A rough, friendly device name from the browser's User-Agent, for "device connected" alerts. */
final class DeviceNames {
    private DeviceNames() { }

    static String describe(String userAgent) {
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
