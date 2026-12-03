package com.example.quickdrop.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PairingServiceTests {
    private final OwnerPinService pins = mock(OwnerPinService.class);
    private final MutableClock clock = new MutableClock();
    private PairingService pairing;

    @BeforeEach
    void setUp() {
        when(pins.authenticationVersion()).thenReturn("pin-v1");
        pairing = new PairingService(pins, clock);
    }

    @Test
    void aCodeWorksExactlyOnce() {
        String token = pairing.current().orElseThrow().token();
        assertThat(token).hasSizeGreaterThanOrEqualTo(43);
        assertThat(pairing.isValid(token)).isTrue();
        assertThat(pairing.consume(token)).isTrue();
        assertThat(pairing.consume(token)).isFalse();
        assertThat(pairing.current().orElseThrow().token()).isNotEqualTo(token);
    }

    @Test
    void wrongOrMissingCodesAreRejected() {
        String token = pairing.current().orElseThrow().token();
        assertThat(pairing.consume("not-the-code")).isFalse();
        assertThat(pairing.consume(null)).isFalse();
        assertThat(pairing.isValid(token)).isTrue();
    }

    @Test
    void codesExpireAfterTwoMinutes() {
        String token = pairing.current().orElseThrow().token();
        clock.advance(PairingService.LIFETIME);
        assertThat(pairing.consume(token)).isFalse();
    }

    @Test
    void theSameCodeIsReusedUntilItIsNearlyExpired() {
        String token = pairing.current().orElseThrow().token();
        clock.advance(Duration.ofSeconds(30));
        assertThat(pairing.current().orElseThrow().token()).isEqualTo(token);
        clock.advance(PairingService.LIFETIME.minus(PairingService.RENEW_BEFORE));
        assertThat(pairing.current().orElseThrow().token()).isNotEqualTo(token);
    }

    @Test
    void changingThePinCancelsAnOutstandingCode() {
        String token = pairing.current().orElseThrow().token();
        when(pins.authenticationVersion()).thenReturn("pin-v2");
        assertThat(pairing.consume(token)).isFalse();
    }

    @Test
    void noCodesWithoutAnOwnerPin() {
        when(pins.authenticationVersion()).thenReturn("");
        assertThat(pairing.current()).isEmpty();
    }

    static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-03T05:00:00Z");
        void advance(Duration duration) { now = now.plus(duration); }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
