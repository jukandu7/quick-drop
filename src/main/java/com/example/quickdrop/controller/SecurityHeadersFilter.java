package com.example.quickdrop.controller;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Browser hardening headers on every response, including early rejections.
 * Runs before the access filters so 401/403/429 responses carry them too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE - 1)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        // Localhost has owner access without a PIN, so no other site may frame the
        // dashboard and trick a click (clickjacking).
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Content-Security-Policy", "frame-ancestors 'none'");
        // Never let a browser reinterpret a download as HTML or script.
        response.setHeader("X-Content-Type-Options", "nosniff");
        // Share and guest-upload tokens live in URLs; keep them off other sites.
        response.setHeader("Referrer-Policy", "same-origin");
        chain.doFilter(request, response);
    }
}
