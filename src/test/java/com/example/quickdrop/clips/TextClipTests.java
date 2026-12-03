package com.example.quickdrop.clips;

import com.example.quickdrop.controller.CsrfProtectionFilter;
import com.example.quickdrop.controller.OwnerAccessFilter;
import com.example.quickdrop.events.FileEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:text-clips")
class TextClipTests {
    @Autowired TextClipService clips;
    @Autowired TextClipRepository repository;
    @Autowired WebApplicationContext context;
    @Autowired OwnerAccessFilter owner;
    @Autowired CsrfProtectionFilter csrf;
    @MockitoBean FileEventService events;

    @BeforeEach
    void clear() {
        repository.deleteAll();
    }

    @Test
    void textIsTrimmedSavedNewestFirstAndAnnounced() {
        clips.add("  first  ");
        clips.add("second https://example.com");
        assertThat(clips.recent()).extracting(TextClip::getText)
                .containsExactly("second https://example.com", "first");
        verify(events, atLeastOnce()).clipsChangedAfterCommit();
    }

    @Test
    void emptyAndOversizedTextIsRejected() {
        assertThatThrownBy(() -> clips.add("   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> clips.add(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> clips.add("x".repeat(TextClipService.MAX_LENGTH + 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(clips.add("x".repeat(TextClipService.MAX_LENGTH)).getText()).hasSize(TextClipService.MAX_LENGTH);
    }

    @Test
    void onlyTheMostRecentClipsAreKept() {
        for (int i = 0; i < TextClipService.KEEP + 5; i++) clips.add("clip " + i);
        assertThat(repository.count()).isEqualTo(TextClipService.KEEP);
        assertThat(clips.recent().getFirst().getText()).isEqualTo("clip " + (TextClipService.KEEP + 4));
    }

    @Test
    void clipsCanBeDeleted() {
        TextClip clip = clips.add("delete me");
        assertThat(clips.delete(clip.getId())).isTrue();
        assertThat(clips.delete(clip.getId())).isFalse();
        assertThat(repository.count()).isZero();
    }

    @Test
    void theHostCanListAndSendText() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        mvc.perform(post("/api/clips").contentType("application/json").content("{\"text\":\"hello\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.text").value("hello"));
        mvc.perform(post("/api/clips").contentType("application/json").content("{\"text\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
        mvc.perform(get("/api/clips"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].text").value("hello"))
                .andExpect(jsonPath("$[0].createdLabel").exists());
    }

    @Test
    void otherDevicesMustSignInFirst() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(owner, csrf).build();
        mvc.perform(get("/api/clips").with(request -> { request.setRemoteAddr("192.0.2.9"); return request; }))
                .andExpect(status().isUnauthorized());
    }
}
