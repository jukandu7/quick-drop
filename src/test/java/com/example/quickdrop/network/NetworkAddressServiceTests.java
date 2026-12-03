package com.example.quickdrop.network;

import com.example.quickdrop.network.NetworkAddressService.AddressChoice;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NetworkAddressServiceTests {
    @TempDir Path folder;

    static final AddressChoice HYPER_V = new AddressChoice("172.19.16.1", "ethernet_32777",
            "Hyper-V Virtual Ethernet Adapter", true, true);
    static final AddressChoice WIFI = new AddressChoice("100.64.129.142", "wireless_32768",
            "Realtek RTL8852BE WiFi 6 802.11ax PCIe Adapter", false, false);
    static final AddressChoice TAILSCALE = new AddressChoice("100.100.1.2", "ethernet_40001",
            "Tailscale Tunnel", false, false);
    static final AddressChoice OTHER = new AddressChoice("192.168.50.2", "net_7", "USB Modem", false, true);

    /** Uses a fixed adapter list instead of the machine's real network cards. */
    static class FixedAdapters extends NetworkAddressService {
        static List<AddressChoice> adapters = List.of();
        FixedAdapters(String configured, Path file) { super(configured, file.toString()); }
        @Override public List<AddressChoice> availableAddresses() { return sorted(adapters); }
    }

    @Test
    void recognizesVirtualAdaptersThatJavaReportsAsPhysical() {
        assertThat(NetworkAddressService.looksVirtual("ethernet_32777", "Hyper-V Virtual Ethernet Adapter")).isTrue();
        assertThat(NetworkAddressService.looksVirtual("eth5", "vEthernet (WSL)")).isTrue();
        assertThat(NetworkAddressService.looksVirtual("docker0", "docker0")).isTrue();
        assertThat(NetworkAddressService.looksVirtual("wireless_32768",
                "Realtek RTL8852BE WiFi 6 802.11ax PCIe Adapter")).isFalse();
        assertThat(NetworkAddressService.looksVirtual("ethernet_1", "Intel(R) Ethernet Connection I219-V")).isFalse();
    }

    @Test
    void wifiAndEthernetComeBeforeOtherAdaptersVpnsAndVirtualAdapters() {
        assertThat(NetworkAddressService.sorted(List.of(HYPER_V, TAILSCALE, OTHER, WIFI)))
                .containsExactly(WIFI, OTHER, TAILSCALE, HYPER_V);
    }

    @Test
    void automaticSelectionSkipsTheHyperVAdapter() {
        FixedAdapters.adapters = List.of(HYPER_V, WIFI);
        var network = new FixedAdapters("", folder.resolve("network.properties"));
        assertThat(network.findLocalIpv4Address()).isEqualTo("100.64.129.142");
    }

    @Test
    void chosenAddressIsRememberedAcrossRestartsWhileThatNetworkExists() {
        Path file = folder.resolve("data/network.properties");
        FixedAdapters.adapters = List.of(WIFI, OTHER);
        new FixedAdapters("", file).selectAddress("192.168.50.2");

        assertThat(new FixedAdapters("", file).selectedAddress()).isEqualTo("192.168.50.2");

        // On a different network the saved choice is ignored rather than leaving no address.
        FixedAdapters.adapters = List.of(WIFI);
        var elsewhere = new FixedAdapters("", file);
        assertThat(elsewhere.selectedAddress()).isEmpty();
        assertThat(elsewhere.findLocalIpv4Address()).isEqualTo("100.64.129.142");
    }

    @Test
    void choosingAutomaticClearsTheSavedAddress() {
        Path file = folder.resolve("network.properties");
        FixedAdapters.adapters = List.of(WIFI, OTHER);
        var network = new FixedAdapters("", file);
        network.selectAddress("192.168.50.2");
        network.selectAddress("");
        assertThat(new FixedAdapters("", file).selectedAddress()).isEmpty();
    }

    @Test
    void configuredAddressWinsAndIsNeverWrittenToTheSettingsFile() {
        Path file = folder.resolve("network.properties");
        FixedAdapters.adapters = List.of(WIFI, OTHER);
        var network = new FixedAdapters("192.168.50.2", file);
        assertThat(network.selectedAddress()).isEqualTo("192.168.50.2");
        network.selectAddress("100.64.129.142");
        assertThat(file).doesNotExist();
    }
}
