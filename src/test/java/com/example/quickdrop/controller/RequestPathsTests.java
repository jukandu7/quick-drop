package com.example.quickdrop.controller;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class RequestPathsTests {

    private static MockHttpServletRequest request(String contextPath, String uri, String servletPath) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setContextPath(contextPath);
        request.setServletPath(servletPath);
        return request;
    }

    @Test
    void stripsPathParametersFromEverySegment() {
        assertThat(RequestPaths.of(request("", "/receive;x=1/abc;jsessionid=2/upload", "")))
                .isEqualTo("/receive/abc/upload");
    }

    @Test
    void prefersTheServletPathAndOtherwiseRemovesTheContextPath() {
        assertThat(RequestPaths.of(request("/app", "/app/upload", "/upload;s=1"))).isEqualTo("/upload");
        assertThat(RequestPaths.of(request("/app", "/app/owner/login;s=1", ""))).isEqualTo("/owner/login");
        assertThat(RequestPaths.of(request("", "/", ""))).isEqualTo("/");
    }
}
