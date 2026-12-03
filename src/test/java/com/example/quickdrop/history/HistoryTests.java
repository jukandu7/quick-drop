package com.example.quickdrop.history;

import com.example.quickdrop.controller.OwnerAccessFilter;
import com.example.quickdrop.controller.OwnerAccessService;
import com.example.quickdrop.events.FileEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:transfer-history")
class HistoryTests {
    static final String IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15";
    static final String ANDROID = "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 Mobile Safari/537.36";

    @Autowired HistoryService history;
    @Autowired HistoryRepository repository;
    @Autowired OwnerAccessService access;
    @Autowired OwnerAccessFilter owner;
    @Autowired WebApplicationContext context;
    @MockitoBean FileEventService events;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    private static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            request.setServerName("192.0.2.1");
            return request;
        };
    }

    @Test
    void uploadsShareDownloadsAndTextAreLoggedWithTheDevice() throws Exception {
        String upload = mvc.perform(multipart("/upload")
                        .file(new MockMultipartFile("file", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8)))
                        .param("expiration", "1h").header("User-Agent", IPHONE))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var token = Pattern.compile("\"shareToken\":\"([^\"]+)\"").matcher(upload);
        assertThat(token.find()).isTrue();

        mvc.perform(get("/share/" + token.group(1)).with(from("192.0.2.7")).header("User-Agent", ANDROID))
                .andExpect(status().isOk());
        // A video player asking for a later part of the file is not a new download.
        mvc.perform(get("/share/" + token.group(1)).with(from("192.0.2.8")).header("User-Agent", IPHONE)
                .header("Range", "bytes=2-")).andExpect(status().is2xxSuccessful());
        mvc.perform(post("/api/clips").contentType("application/json").content("{\"text\":\"secret words\"}")
                .with(from("192.0.2.9")).header("User-Agent", IPHONE)).andExpect(status().isCreated());

        mvc.perform(get("/api/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].kind").value("text"))
                .andExpect(jsonPath("$[0].title").value("12 characters of text"))
                .andExpect(jsonPath("$[0].detail").value("Text sent from an iPhone"))
                .andExpect(jsonPath("$[1].kind").value("downloaded"))
                .andExpect(jsonPath("$[1].title").value("notes.txt"))
                .andExpect(jsonPath("$[1].detail").value("Downloaded with a share link on an Android phone · 5 B"))
                .andExpect(jsonPath("$[2].kind").value("uploaded"))
                .andExpect(jsonPath("$[2].detail").value("Uploaded from the host computer · 5 B"));
        assertThat(repository.findAll()).noneMatch(entry -> String.valueOf(entry.getSubject()).contains("secret"));
        verify(events, atLeastOnce()).historyChanged();
    }

    @Test
    void theHostComputerIsCalledByItsNameOnEveryDevice() {
        HistoryEntry upload = new HistoryEntry(java.time.Instant.now(), HistoryEntry.Kind.UPLOADED, "a.txt", 1L, "This computer");
        assertThat(HistoryController.HistoryView.of(upload, "James's laptop").detail()).isEqualTo("Uploaded from James's laptop · 1 B");
        assertThat(HistoryController.HistoryView.of(upload, "").detail()).isEqualTo("Uploaded from the host computer · 1 B");
        HistoryEntry phone = new HistoryEntry(java.time.Instant.now(), HistoryEntry.Kind.UPLOADED, "b.txt", 1L, "An iPhone");
        assertThat(HistoryController.HistoryView.of(phone, "James's laptop").detail()).isEqualTo("Uploaded from an iPhone · 1 B");
    }

    @Test
    void signInsAreLogged() {
        MockHttpServletRequest phone = new MockHttpServletRequest();
        phone.setRemoteAddr("192.0.2.7");
        phone.addHeader("User-Agent", ANDROID);
        access.authenticate(phone);
        assertThat(history.recent()).singleElement().satisfies(entry -> {
            assertThat(entry.getKind()).isEqualTo(HistoryEntry.Kind.SIGNED_IN);
            assertThat(entry.getDevice()).isEqualTo("An Android phone");
        });
    }

    @Test
    void aQuickRepeatIsLoggedOnceAndOnlyTheNewestEntriesAreKept() {
        history.record(HistoryEntry.Kind.DOWNLOADED, "movie.mp4", 9L, "An iPhone");
        history.record(HistoryEntry.Kind.DOWNLOADED, "movie.mp4", 9L, "An iPhone");
        assertThat(repository.count()).isEqualTo(1);

        for (int i = 0; i < HistoryService.KEEP + 5; i++) history.record(HistoryEntry.Kind.UPLOADED, "file " + i, 1L, "A Mac");
        assertThat(repository.count()).isEqualTo(HistoryService.KEEP);
        assertThat(history.recent().getFirst().getSubject()).isEqualTo("file " + (HistoryService.KEEP + 4));
        assertThat(history.recent()).hasSize(50);
    }

    @Test
    void longNamesAreShortenedToOneLine() {
        assertThat(HistoryService.shorten("first line\nsecond line")).isEqualTo("first line");
        assertThat(HistoryService.shorten("x".repeat(500))).hasSize(HistoryService.SUBJECT_LENGTH).endsWith("…");
        assertThat(HistoryService.shorten(null)).isNull();
    }

    @Test
    void onlyTheOwnerCanSeeOrClearIt() throws Exception {
        history.record(HistoryEntry.Kind.UPLOADED, "a.txt", 1L, "A Mac");
        MockMvc guarded = MockMvcBuilders.webAppContextSetup(context).addFilters(owner).build();
        guarded.perform(get("/api/history").with(from("192.0.2.7"))).andExpect(status().isUnauthorized());
        guarded.perform(delete("/api/history").with(from("192.0.2.7"))).andExpect(status().isUnauthorized());
        assertThat(repository.count()).isEqualTo(1);

        mvc.perform(delete("/api/history")).andExpect(status().isNoContent());
        assertThat(repository.count()).isZero();
    }
}
