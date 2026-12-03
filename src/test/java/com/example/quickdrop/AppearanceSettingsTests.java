package com.example.quickdrop;

import com.example.quickdrop.appearance.AppearanceService;
import com.example.quickdrop.controller.CsrfProtectionFilter;
import com.example.quickdrop.controller.OwnerAccessFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:appearance-settings")
class AppearanceSettingsTests {
    @Autowired WebApplicationContext context;
    @Autowired OwnerAccessFilter owner;
    @Autowired CsrfProtectionFilter csrf;
    @Autowired AppearanceService appearance;
    MockMvc mvc;

    @BeforeEach void setup() {
        appearance.update("", AppearanceService.DEFAULT_ACCENT);
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(owner, csrf).build();
    }

    @Test void ownerCanNameTheComputerAndPickAColour() throws Exception {
        var page = mvc.perform(get("/owner/appearance")).andReturn();
        assertThat(page.getResponse().getStatus()).isEqualTo(200);
        String html = page.getResponse().getContentAsString();
        assertThat(html).contains("Computer name", "value=\"violet\"", "name=\"_csrf\"");
        var token = Pattern.compile("id=\"csrf-token\"[^>]*content=\"([^\"]+)\"").matcher(html);
        assertThat(token.find()).isTrue();

        var saved = mvc.perform(post("/owner/appearance")
                .session((MockHttpSession) page.getRequest().getSession())
                .contentType("application/x-www-form-urlencoded")
                .param("_csrf", token.group(1)).param("name", "Den <PC>").param("accent", "violet")).andReturn();
        assertThat(saved.getResponse().getStatus()).isEqualTo(302);
        assertThat(saved.getResponse().getRedirectedUrl()).isEqualTo("/owner/appearance?saved");
        assertThat(appearance.hostName()).isEqualTo("Den <PC>");
        assertThat(appearance.accent()).isEqualTo("violet");

        String dashboard = mvc.perform(get("/")).andReturn().getResponse().getContentAsString();
        assertThat(dashboard).contains("data-accent=\"violet\"", "Den &lt;PC&gt;", "<title>Den &lt;PC&gt; · Quick Drop</title>")
                .doesNotContain("Den <PC>");
    }

    @Test void invalidChoicesAreRejectedAndKeepTheTypedName() throws Exception {
        var page = mvc.perform(get("/owner/appearance")).andReturn();
        var token = Pattern.compile("id=\"csrf-token\"[^>]*content=\"([^\"]+)\"")
                .matcher(page.getResponse().getContentAsString());
        assertThat(token.find()).isTrue();
        var result = mvc.perform(post("/owner/appearance")
                .session((MockHttpSession) page.getRequest().getSession())
                .contentType("application/x-www-form-urlencoded")
                .param("_csrf", token.group(1)).param("name", "Typed").param("accent", "neon")).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(result.getResponse().getContentAsString()).contains("value=\"Typed\"", "Choose one of the listed colours.");
        assertThat(appearance.accent()).isEqualTo(AppearanceService.DEFAULT_ACCENT);
    }

    @Test void guestsAndForgedRequestsCannotChangeAppearance() throws Exception {
        var denied = mvc.perform(get("/owner/appearance").with(request -> {
            request.setRemoteAddr("192.0.2.1"); return request;
        })).andReturn();
        assertThat(denied.getResponse().getStatus()).isEqualTo(401);
        var forged = mvc.perform(post("/owner/appearance").param("name", "x").param("accent", "rose")).andReturn();
        assertThat(forged.getResponse().getStatus()).isEqualTo(403);
        assertThat(appearance.accent()).isEqualTo(AppearanceService.DEFAULT_ACCENT);
    }
}
