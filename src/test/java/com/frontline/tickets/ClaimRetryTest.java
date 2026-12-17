package com.frontline.tickets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Sample data: event 1 has ticket type 2 "Early bird" (capacity 50);
// event 2 has ticket type 3 "Conference pass" (capacity 5).
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimRetryTest {

    private static final String KEY = "ama-claim-001";

    @Autowired
    private MockMvc mockMvc;

    private ResultActions claim(String key, long eventId, long ticketTypeId, int quantity, String buyerName)
            throws Exception {
        String body = "{\"ticketTypeId\":" + ticketTypeId + ",\"quantity\":" + quantity
                + ",\"buyerName\":\"" + buyerName + "\"}";
        return mockMvc.perform(post("/api/events/" + eventId + "/claims").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void expectClaimCount(int expected) throws Exception {
        mockMvc.perform(get("/api/claims")).andExpect(jsonPath("$.length()").value(expected));
    }

    @Test
    void aRetriedRequestReplaysTheOriginalAndCreatesNoDuplicate() throws Exception {
        MvcResult first = claim(KEY, 1, 2, 2, "Ama Mensah")
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andReturn();
        MvcResult retry = claim(KEY, 1, 2, 2, "Ama Mensah")
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();

        assertThat(retry.getResponse().getHeader("Location")).isEqualTo(first.getResponse().getHeader("Location"));
        assertThat(retry.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        expectClaimCount(1);
    }

    @Test
    void treatsAnUntrimmedBuyerNameAsTheSameRequest() throws Exception {
        claim(KEY, 1, 2, 2, "Ama Mensah").andExpect(status().isCreated());
        claim(KEY, 1, 2, 2, "  Ama Mensah ").andExpect(header().string("Idempotent-Replayed", "true"));
        expectClaimCount(1);
    }

    @Test
    void refusesTheSameKeyForADifferentQuantity() throws Exception {
        claim(KEY, 1, 2, 2, "Ama Mensah").andExpect(status().isCreated());
        claim(KEY, 1, 2, 3, "Ama Mensah")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
                .andExpect(jsonPath("$.fields['Idempotency-Key']").exists());
        expectClaimCount(1);
    }

    @Test
    void refusesTheSameKeyForAnotherEvent() throws Exception {
        claim(KEY, 1, 2, 1, "Ama Mensah").andExpect(status().isCreated());
        claim(KEY, 2, 3, 1, "Ama Mensah")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void refusesTheSameKeyWhenTheBuyerNameDiffersInCase() throws Exception {
        claim(KEY, 1, 2, 1, "Ama Mensah").andExpect(status().isCreated());
        claim(KEY, 1, 2, 1, "ama mensah").andExpect(status().isUnprocessableContent());
    }

    @Test
    void requiresAnIdempotencyKey() throws Exception {
        mockMvc.perform(post("/api/events/1/claims").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticketTypeId\":2,\"quantity\":1,\"buyerName\":\"Ama Mensah\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['Idempotency-Key']").exists());
        expectClaimCount(0);
    }

    @Test
    void rejectsABlankIdempotencyKey() throws Exception {
        claim(" ", 1, 2, 1, "Ama Mensah")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['Idempotency-Key']").exists());
    }

    @Test
    void acceptsAKeyOf255CharactersAndRejects256() throws Exception {
        claim("k".repeat(255), 1, 2, 1, "Ama Mensah").andExpect(status().isCreated());
        claim("k".repeat(256), 1, 2, 1, "Ama Mensah")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['Idempotency-Key']").exists());
    }

    @Test
    void releasesTheKeyAfterSoldOutSoARetrySucceedsOnceSeatsAreAdded() throws Exception {
        claim("kofi-claim-001", 2, 3, 5, "Kofi Boateng").andExpect(status().isCreated());
        claim(KEY, 2, 3, 1, "Ama Mensah").andExpect(status().isConflict());

        mockMvc.perform(put("/api/events/2/ticket-types/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Conference pass\",\"price\":300.00,\"capacity\":6}"))
                .andExpect(status().isOk());

        claim(KEY, 2, 3, 1, "Ama Mensah")
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"));
        expectClaimCount(2);
    }

    @Test
    void releasesTheKeyAfterAnUnknownEvent() throws Exception {
        claim(KEY, 99, 2, 1, "Ama Mensah").andExpect(status().isNotFound());
        claim(KEY, 1, 2, 1, "Ama Mensah").andExpect(status().isCreated());
    }

    @Test
    void stillReplaysAfterTheTicketTypeIsDeleted() throws Exception {
        claim(KEY, 1, 2, 2, "Ama Mensah").andExpect(status().isCreated());
        mockMvc.perform(delete("/api/events/1/ticket-types/2")).andExpect(status().isNoContent());

        claim(KEY, 1, 2, 2, "Ama Mensah")
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"));
        expectClaimCount(1);
    }
}
