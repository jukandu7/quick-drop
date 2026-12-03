package com.example.quickdrop.network;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class NetworkAddressService {
    private static final Logger log = LoggerFactory.getLogger(NetworkAddressService.class);

    // Java only marks sub-interfaces as virtual, so Hyper-V, WSL, Docker and VM
    // adapters look like real network cards. Recognize them by name instead.
    private static final Pattern VIRTUAL = Pattern.compile(
            "hyper-v|vethernet|default switch|virtual|\\bwsl\\b|docker|vmware|virtualbox|vbox"
                    + "|loopback|npcap|bluetooth|host-only",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VPN = Pattern.compile(
            "vpn|tailscale|wireguard|zerotier|openvpn|nordlynx|anyconnect|globalprotect|fortinet|forticlient"
                    + "|\\btap\\b|tap-|\\btun\\d*\\b|\\butun\\d*\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LOCAL_NETWORK = Pattern.compile(
            "wi-?fi|wireless|wlan|802\\.11|ethernet|^eth\\d|^en\\d|^wl",
            Pattern.CASE_INSENSITIVE);

    private final Path settingsFile;
    private final boolean configuredByProperty;
    private volatile String selectedAddress;

    public NetworkAddressService(
            @Value("${quickdrop.network-address:}") String configuredAddress,
            @Value("${quickdrop.network-settings-file:data/network.properties}") String settingsFile) {
        this.settingsFile = Path.of(settingsFile).toAbsolutePath().normalize();
        String configured = configuredAddress == null ? "" : configuredAddress.trim();
        this.configuredByProperty = !configured.isEmpty();
        this.selectedAddress = configuredByProperty ? configured : restoreSavedAddress();
    }

    public String selectedAddress() { return selectedAddress; }

    /** Applies the owner's choice now and remembers it for the next start ("" means automatic). */
    public void selectAddress(String address) {
        String selected = address == null ? "" : address.trim();
        if (!selected.isEmpty() && availableAddresses().stream().noneMatch(a -> a.address().equals(selected)))
            throw new IllegalArgumentException("That address is no longer available. Choose an active network address.");
        selectedAddress = selected;
        if (!configuredByProperty) save(selected);
    }

    public String findLocalIpv4Address() {
        List<AddressChoice> choices = availableAddresses();
        String selected = selectedAddress;
        if (!selected.isBlank()) {
            // Never replace an explicit LAN selection with a VPN address silently.
            return choices.stream().filter(a -> a.address().equals(selected)).map(AddressChoice::address)
                    .findFirst().orElse(null);
        }
        return choices.stream().map(AddressChoice::address).findFirst().orElse(null);
    }

    public List<AddressChoice> availableAddresses() {
        List<AddressChoice> choices = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface adapter = interfaces.nextElement();
                if (!adapter.isUp() || adapter.isLoopback()) continue;
                for (InetAddress address : Collections.list(adapter.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isAnyLocalAddress()
                            && !address.isLoopbackAddress() && !address.isLinkLocalAddress()
                            && !address.isMulticastAddress()) {
                        String name = adapter.getName();
                        String displayName = Objects.requireNonNullElse(adapter.getDisplayName(), name);
                        boolean virtual = adapter.isVirtual() || looksVirtual(name, displayName);
                        choices.add(new AddressChoice(address.getHostAddress(), name, displayName,
                                virtual, address.isSiteLocalAddress()));
                    }
                }
            }
        } catch (SocketException ignored) {
            return List.of();
        }
        return sorted(choices);
    }

    static boolean looksVirtual(String name, String displayName) {
        return VIRTUAL.matcher(displayName).find() || VIRTUAL.matcher(name).find();
    }

    /** Wi-Fi and Ethernet first, then other adapters, then VPNs, then virtual adapters. */
    static List<AddressChoice> sorted(List<AddressChoice> choices) {
        return choices.stream().sorted(Comparator.comparingInt(AddressChoice::rank)
                .thenComparing(a -> !a.privateAddress()).thenComparing(AddressChoice::interfaceName)
                .thenComparing(AddressChoice::address)).toList();
    }

    private String restoreSavedAddress() {
        if (!Files.isRegularFile(settingsFile)) return "";
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(settingsFile)) {
            properties.load(input);
        } catch (IOException | IllegalArgumentException exception) {
            log.warn("Could not read saved network address; using automatic selection", exception);
            return "";
        }
        String saved = properties.getProperty("address", "").trim();
        // A laptop moves between networks: only restore a choice that exists right now.
        if (saved.isEmpty() || availableAddresses().stream().noneMatch(a -> a.address().equals(saved))) return "";
        return saved;
    }

    private void save(String address) {
        Properties properties = new Properties();
        properties.setProperty("address", address);
        try {
            Files.createDirectories(settingsFile.getParent());
            Path temporary = Files.createTempFile(settingsFile.getParent(), "network-", ".tmp");
            try {
                try (OutputStream output = Files.newOutputStream(temporary)) {
                    properties.store(output, "Quick Drop network address (empty = automatic)");
                }
                Files.move(temporary, settingsFile, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException exception) {
            // The choice still applies until restart; only remembering it failed.
            log.warn("Could not save the network address choice", exception);
        }
    }

    public record AddressChoice(String address, String interfaceName, String displayName,
                                boolean virtual, boolean privateAddress) {
        public String label() {
            return address + " — " + displayName + " (" + interfaceName + ")" + (virtual ? " [virtual]" : "");
        }

        int rank() {
            String names = displayName + " " + interfaceName;
            if (virtual) return 3;
            if (VPN.matcher(names).find()) return 2;
            if (LOCAL_NETWORK.matcher(displayName).find() || LOCAL_NETWORK.matcher(interfaceName).find()) return 0;
            return 1;
        }
    }
}
