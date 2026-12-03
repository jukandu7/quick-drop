package com.example.quickdrop.controller;

import com.example.quickdrop.events.FileEventService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeviceNamesTests {
    @Test
    void commonBrowsersGetFriendlyNames() {
        assertThat(DeviceNames.describe("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15"))
                .isEqualTo("An iPhone");
        assertThat(DeviceNames.describe("Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 Mobile Safari/537.36"))
                .isEqualTo("An Android phone");
        assertThat(DeviceNames.describe("Mozilla/5.0 (Linux; Android 14; SM-X710) AppleWebKit/537.36 Safari/537.36"))
                .isEqualTo("An Android tablet");
        assertThat(DeviceNames.describe("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"))
                .isEqualTo("A Windows PC");
        assertThat(DeviceNames.describe("Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) AppleWebKit/605.1.15"))
                .isEqualTo("A Mac");
        assertThat(DeviceNames.describe(null)).isEqualTo("A device");
        assertThat(DeviceNames.describe("curl/8.5")).isEqualTo("A device");
    }

    @Test
    void signingInAnnouncesTheDeviceToOpenDashboards() {
        OwnerPinService pins = mock(OwnerPinService.class);
        when(pins.authenticationVersion()).thenReturn("pin-v1");
        FileEventService events = mock(FileEventService.class);
        OwnerAccessService access = new OwnerAccessService(pins);
        access.setEvents(events);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)");
        access.authenticate(request);
        verify(events).deviceConnected("An iPhone");
    }
}
