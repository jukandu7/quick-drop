package com.example.quickdrop.controller;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ZipEntryNameTests {

    @Test
    void flattensPathSeparatorsSoEntriesCannotEscapeTheExtractFolder() {
        Set<String> used = new HashSet<>();
        assertThat(DownloadController.uniqueEntryName("..\\..\\evil.bat", used)).isEqualTo(".._.._evil.bat");
        assertThat(DownloadController.uniqueEntryName("../notes.txt", used)).isEqualTo(".._notes.txt");
        assertThat(DownloadController.uniqueEntryName("..", used)).isEqualTo("file");
    }

    @Test
    void renamesEntriesThatWouldCollideAfterFlattening() {
        Set<String> used = new HashSet<>();
        assertThat(DownloadController.uniqueEntryName("a_b.txt", used)).isEqualTo("a_b.txt");
        assertThat(DownloadController.uniqueEntryName("a/b.txt", used)).isEqualTo("a_b (1).txt");
        assertThat(DownloadController.uniqueEntryName("A_B.txt", used)).isEqualTo("A_B (2).txt");
    }

    @Test
    void leavesOrdinaryNamesUnchanged() {
        assertThat(DownloadController.uniqueEntryName("report final.pdf", new HashSet<>()))
                .isEqualTo("report final.pdf");
    }
}
