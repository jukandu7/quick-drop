package com.example.quickdrop.controller;

import jakarta.servlet.http.HttpServletRequest;

/** One normalization rule for every filter that routes or authorizes by path. */
final class RequestPaths {

    private RequestPaths() { }

    /**
     * The application-relative path with ";param" segments removed, so
     * "/upload;jsessionid=x" and "/upload" are always treated the same.
     */
    static String of(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isBlank()) {
            path = request.getRequestURI();
            String contextPath = request.getContextPath();
            if (!contextPath.isEmpty() && path.startsWith(contextPath)) {
                path = path.substring(contextPath.length());
            }
        }
        return path.replaceAll(";[^/]*", "");
    }
}
