package com.example.quickdrop.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OwnerPinServiceTests {

    @TempDir
    Path temporaryDirectory;

    private Path pinFile;
    private OwnerPinService pinService;

    @BeforeEach
    void setUp() throws Exception {
        pinFile = temporaryDirectory.resolve("owner-auth.properties");
        pinService = new OwnerPinService(pinFile);
        pinService.load();
    }

    @Test
    void initialPinIsPersistedAndCanBeReloaded() throws Exception {
        assertThat(pinService.isConfigured()).isFalse();

        pinService.save("0123");

        assertThat(pinService.isConfigured()).isTrue();
        assertThat(pinService.matches("0123")).isTrue();
        assertThat(pinService.authenticationVersion()).isNotEmpty();
        OwnerPinService reloaded = new OwnerPinService(pinFile);
        reloaded.load();
        assertThat(reloaded.matches("0123")).isTrue();
        assertThat(reloaded.authenticationVersion())
                .isEqualTo(pinService.authenticationVersion());
    }

    @Test
    void samePinDoesNotRewriteFileRotateAuthenticationOrSignOutRemoteDevices() throws Exception {
        pinService.save("0123");
        byte[] originalFile = Files.readAllBytes(pinFile);
        String originalVersion = pinService.authenticationVersion();
        OwnerAccessService accessService = new OwnerAccessService(pinService);
        MockHttpServletRequest remoteRequest = remoteRequest();
        accessService.authenticate(remoteRequest);
        assertThat(accessService.isRemoteAuthenticated(remoteRequest)).isTrue();

        assertThatThrownBy(() -> pinService.save("0123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Your new PIN is the same as your current PIN. Choose a different PIN.");

        assertThat(Files.readAllBytes(pinFile)).isEqualTo(originalFile);
        assertThat(pinService.authenticationVersion()).isEqualTo(originalVersion);
        assertThat(pinService.matches("0123")).isTrue();
        assertThat(accessService.isRemoteAuthenticated(remoteRequest)).isTrue();
        try (var files = Files.list(temporaryDirectory)) {
            assertThat(files.toList()).containsExactly(pinFile);
        }
    }

    @Test
    void changedPinPersistsAndInvalidatesPreviouslyAuthenticatedRemoteSessions() throws Exception {
        pinService.save("0123");
        byte[] originalFile = Files.readAllBytes(pinFile);
        String originalVersion = pinService.authenticationVersion();
        OwnerAccessService accessService = new OwnerAccessService(pinService);
        MockHttpServletRequest remoteRequest = remoteRequest();
        accessService.authenticate(remoteRequest);

        pinService.save("9876");

        assertThat(Files.readAllBytes(pinFile)).isNotEqualTo(originalFile);
        assertThat(pinService.authenticationVersion()).isNotEqualTo(originalVersion);
        assertThat(pinService.matches("9876")).isTrue();
        assertThat(pinService.matches("0123")).isFalse();
        assertThat(accessService.isRemoteAuthenticated(remoteRequest)).isFalse();
        OwnerPinService reloaded = new OwnerPinService(pinFile);
        reloaded.load();
        assertThat(reloaded.matches("9876")).isTrue();
        assertThat(reloaded.matches("0123")).isFalse();
        assertThat(reloaded.authenticationVersion()).isEqualTo(pinService.authenticationVersion());
        accessService.authenticate(remoteRequest);
        assertThat(accessService.isRemoteAuthenticated(remoteRequest)).isTrue();
    }

    @Test
    void signingOutEverywhereEndsRemoteSessionsButKeepsThePin() throws Exception {
        pinService.save("0123");
        OwnerAccessService accessService = new OwnerAccessService(pinService);
        MockHttpServletRequest remoteRequest = remoteRequest();
        accessService.authenticate(remoteRequest);
        String before = pinService.authenticationVersion();

        pinService.signOutEverywhere();

        assertThat(accessService.isRemoteAuthenticated(remoteRequest)).isFalse();
        assertThat(pinService.authenticationVersion()).isNotEqualTo(before);
        assertThat(pinService.matches("0123")).isTrue();
        accessService.authenticate(remoteRequest);
        assertThat(accessService.isRemoteAuthenticated(remoteRequest)).isTrue();
    }

    @Test
    void sessionsNeverHoldThePinHash() throws Exception {
        pinService.save("0123");
        java.util.Properties saved = new java.util.Properties();
        try (var input = Files.newInputStream(pinFile)) {
            saved.load(input);
        }
        String storedHash = saved.getProperty("hash");
        assertThat(storedHash).isNotBlank();
        assertThat(pinService.authenticationVersion()).doesNotContain(storedHash);
    }

    @Test
    void invalidPinDoesNotMutateExistingConfiguration() throws Exception {
        pinService.save("0123");
        byte[] originalFile = Files.readAllBytes(pinFile);
        String originalVersion = pinService.authenticationVersion();

        for (String invalid : new String[]{null, "", "123", "1234567890123", "abcd", "12a4", " 1234", "1234 ", "１２３４"}) {
            assertThatThrownBy(() -> pinService.save(invalid))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Use 4 to 12 numerical digits for the owner PIN.");
            assertThat(Files.readAllBytes(pinFile)).isEqualTo(originalFile);
            assertThat(pinService.authenticationVersion()).isEqualTo(originalVersion);
        }
        assertThat(pinService.matches("0123")).isTrue();
    }

    @Test
    void changingPinRequiresCurrentPinAndInitialSetupDoesNot() throws Exception {
        pinService.updatePin("0123", null);
        byte[] original = Files.readAllBytes(pinFile);
        for (String current : new String[]{null, "", "9999", "bad"}) {
            assertThatThrownBy(() -> pinService.updatePin("9876", current))
                    .isInstanceOf(OwnerPinService.InvalidCurrentPinException.class);
            assertThat(Files.readAllBytes(pinFile)).isEqualTo(original);
        }
        pinService.updatePin("9876", "0123");
        assertThat(pinService.matches("9876")).isTrue();
        assertThat(pinService.matches("0123")).isFalse();
    }

    private MockHttpServletRequest remoteRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.25");
        request.setServerName("192.168.1.10");
        return request;
    }
}
