package com.example.quickdrop.presentation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DisplayFormatsTests {
    private static final long GB = 1024L * 1024 * 1024;

    @Test
    void storageLabelUsesReadableUnitsForBothNumbers() {
        assertThat(DisplayFormats.storage(0, 5 * GB)).isEqualTo("0 B of 5 GB used");
        assertThat(DisplayFormats.storage(3 * GB + GB / 2, 5 * GB)).isEqualTo("3.50 GB of 5 GB used");
    }

    @Test
    void storagePercentIsRoundedAndKeptBetweenZeroAndOneHundred() {
        assertThat(DisplayFormats.storagePercent(0, 5 * GB)).isZero();
        assertThat(DisplayFormats.storagePercent(GB, 5 * GB)).isEqualTo(20);
        assertThat(DisplayFormats.storagePercent(6 * GB, 5 * GB)).isEqualTo(100);
        assertThat(DisplayFormats.storagePercent(10, 0)).isZero();
    }
}
