package com.example.quickdrop.controller;

import com.example.quickdrop.network.PublicUrlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PairingControllerTests {
    private final PairingService pairing = mock(PairingService.class);
    private final OwnerAccessService access = mock(OwnerAccessService.class);
    private final PublicUrlService urls = mock(PublicUrlService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new PairingController(pairing, access, urls)).build();
        when(urls.currentBaseUrl()).thenReturn("http://192.168.1.20:8080");
    }

    @Test
    void hostGetsAPairingLinkForItsQrCode() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(true);
        when(pairing.current()).thenReturn(Optional.of(
                new PairingService.Pairing("abc123", Instant.parse("2026-12-03T05:02:00Z"))));
        mvc.perform(post("/owner/pairing"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.url").value("http://192.168.1.20:8080/pair/abc123"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-03T05:02:00Z"));
    }

    @Test
    void otherDevicesCannotCreatePairingCodes() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(false);
        mvc.perform(post("/owner/pairing")).andExpect(status().isForbidden());
        verify(pairing, never()).current();
    }

    @Test
    void noPinMeansNoPairing() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(true);
        when(pairing.current()).thenReturn(Optional.empty());
        mvc.perform(post("/owner/pairing")).andExpect(status().isConflict());
    }

    @Test
    void openingTheLinkOnlyShowsAConfirmButton() throws Exception {
        when(pairing.isValid("abc123")).thenReturn(true);
        mvc.perform(get("/pair/abc123"))
                .andExpect(status().isOk())
                .andExpect(view().name("pair"))
                .andExpect(model().attribute("valid", true));
        verify(pairing, never()).consume(any());
        verify(access, never()).authenticate(any());
    }

    @Test
    void confirmingSignsTheDeviceInAndUsesTheCodeUp() throws Exception {
        when(pairing.consume("abc123")).thenReturn(true);
        mvc.perform(post("/pair/abc123"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/"));
        verify(access).authenticate(any());
    }

    @Test
    void anExpiredOrUsedCodeNeverSignsIn() throws Exception {
        when(pairing.isValid("old")).thenReturn(false);
        when(pairing.consume("old")).thenReturn(false);
        mvc.perform(get("/pair/old")).andExpect(status().isGone()).andExpect(model().attribute("valid", false));
        mvc.perform(post("/pair/old")).andExpect(status().isGone()).andExpect(model().attribute("valid", false));
        verify(access, never()).authenticate(any());
    }
}
