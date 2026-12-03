package com.example.quickdrop.tls;

import com.example.quickdrop.controller.OwnerAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HttpsSettingsControllerTests {
    private final BuiltInHttpsService https = mock(BuiltInHttpsService.class);
    private final OwnerAccessService access = mock(OwnerAccessService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new HttpsSettingsController(https, access)).build();
    }

    @Test
    void theHostComputerTurnsHttpsOn() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(true);
        mvc.perform(post("/owner/https").param("enabled", "true"))
                .andExpect(status().isFound())
                .andExpect(flash().attributeExists("notice"));
        verify(https).switchTo(true);
    }

    @Test
    void otherDevicesCannotChangeHowQuickDropStarts() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(false);
        mvc.perform(post("/owner/https").param("enabled", "true")).andExpect(status().isForbidden());
        mvc.perform(post("/owner/https/trust-this-computer")).andExpect(status().isForbidden());
        verify(https, never()).switchTo(anyBoolean());
        verify(https, never()).trustOnThisComputer();
    }

    @Test
    void aHandConfiguredCertificateIsLeftAlone() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(true);
        when(https.manualTls()).thenReturn(true);
        mvc.perform(post("/owner/https").param("enabled", "false")).andExpect(status().isConflict());
        verify(https, never()).switchTo(anyBoolean());
    }

    @Test
    void signedInDevicesCanDownloadTheCertificate() throws Exception {
        when(https.certificate()).thenReturn(Optional.of(new byte[]{1, 2}));
        mvc.perform(get("/owner/https/certificate"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/x-x509-ca-cert"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"quickdrop-ca.crt\""))
                .andExpect(content().bytes(new byte[]{1, 2}));
        when(https.certificate()).thenReturn(Optional.empty());
        mvc.perform(get("/owner/https/certificate")).andExpect(status().isNotFound());
    }
}
