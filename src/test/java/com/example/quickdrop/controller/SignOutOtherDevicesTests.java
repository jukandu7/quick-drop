package com.example.quickdrop.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SignOutOtherDevicesTests {
    private final OwnerAccessService access = mock(OwnerAccessService.class);
    private final OwnerPinService pins = mock(OwnerPinService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new OwnerController(access, pins, new LoginThrottle())).build();
    }

    @Test
    void theHostComputerCanSignEveryoneElseOut() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(true);
        mvc.perform(post("/owner/sign-out-others"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attributeExists("pinNotice"));
        verify(pins).signOutEverywhere();
    }

    @Test
    void aSignedInPhoneCannotSignOutTheOthers() throws Exception {
        when(access.isLocalRequest(any())).thenReturn(false);
        mvc.perform(post("/owner/sign-out-others")).andExpect(status().isForbidden());
        verify(pins, never()).signOutEverywhere();
    }
}
