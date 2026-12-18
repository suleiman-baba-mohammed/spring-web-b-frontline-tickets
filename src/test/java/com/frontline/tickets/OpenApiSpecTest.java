package com.frontline.tickets;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiSpecTest {

    // Maven sets basedir to the project folder; other runners start there anyway.
    private static final Path EXPORTED_SPEC = Path.of(System.getProperty("basedir", "."), "openapi.json");

    @Autowired
    private MockMvc mockMvc;

    private String liveSpec() throws Exception {
        return mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void describesTheApi() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.info.title").value("Frontline Tickets API"))
                .andExpect(jsonPath("$.tags[*].name").value(hasItems("Events", "Ticket types", "Claims",
                        "Availability")));
    }

    @Test
    void documentsTheStatusCodesTheEndpointsReallyReturn() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/events'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/events'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/events/{id}'].delete.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/events/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/events/{eventId}/claims'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/events/{eventId}/claims'].post.responses['422']").exists());
    }

    @Test
    void documentsTheIdempotencyKeyAsRequired() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/events/{eventId}/claims'].post.parameters"
                        + "[?(@.name == 'Idempotency-Key')].required").value(hasItems(true)));
    }

    @Test
    void listsEveryErrorCode() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.schemas.ApiError.properties.code.enum").value(hasItems(
                        "SOLD_OUT", "REQUEST_IN_PROGRESS", "TICKET_TYPE_NOT_IN_EVENT", "IDEMPOTENCY_KEY_REUSED")));
    }

    // Fails when the code changes but openapi.json was not exported again; see the README for how.
    @Test
    void exportedSpecMatchesTheLiveSpec() throws Exception {
        Map<String, Object> live = JsonPath.read(liveSpec(), "$");
        Map<String, Object> exported = JsonPath.read(Files.readString(EXPORTED_SPEC), "$");
        // The server address depends on where the app runs, so it is left out of the comparison.
        live.remove("servers");
        exported.remove("servers");

        assertThat(exported).isEqualTo(live);
    }
}
