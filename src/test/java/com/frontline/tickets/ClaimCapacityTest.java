package com.frontline.tickets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Sample data: ticket type 3 "Conference pass" of event 2 has capacity 5;
// ticket type 1 "General admission" of event 1 has capacity 500. The maximum per claim is 100.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimCapacityTest {

    @Autowired
    private MockMvc mockMvc;

    private ResultActions claim(long eventId, long ticketTypeId, int quantity) throws Exception {
        String body = "{\"ticketTypeId\":" + ticketTypeId + ",\"quantity\":" + quantity
                + ",\"buyerName\":\"Ama Mensah\"}";
        return mockMvc.perform(post("/api/events/" + eventId + "/claims")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void issuesTheLastTicket() throws Exception {
        claim(2, 3, 4).andExpect(status().isCreated());
        claim(2, 3, 1).andExpect(status().isCreated());
    }

    @Test
    void refusesAClaimOnceSoldOut() throws Exception {
        claim(2, 3, 5).andExpect(status().isCreated());
        claim(2, 3, 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOLD_OUT"))
                .andExpect(jsonPath("$.remaining").value(0));
    }

    @Test
    void refusesTheWholeClaimWhenNotEnoughAreLeft() throws Exception {
        claim(2, 3, 4).andExpect(status().isCreated());
        claim(2, 3, 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOLD_OUT"))
                .andExpect(jsonPath("$.remaining").value(1));
        // Nothing was issued for the refused claim, so the one remaining ticket can still be claimed.
        mockMvc.perform(get("/api/events/2/claims")).andExpect(jsonPath("$.length()").value(1));
        claim(2, 3, 1).andExpect(status().isCreated());
    }

    @Test
    void acceptsTheMaximumQuantity() throws Exception {
        claim(1, 1, 100).andExpect(status().isCreated());
    }

    @Test
    void rejectsMoreThanTheMaximumQuantityWithFieldDetail() throws Exception {
        claim(1, 1, 101)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.quantity").exists())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void honoursExistingClaimsWhenCapacityIsCutBelowThem() throws Exception {
        claim(2, 3, 4).andExpect(status().isCreated());
        mockMvc.perform(put("/api/events/2/ticket-types/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Conference pass\",\"price\":300.00,\"capacity\":2}"))
                .andExpect(status().isOk());

        claim(2, 3, 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.remaining").value(0));
        mockMvc.perform(get("/api/claims/1")).andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void keepsRemainingOutOfOtherErrorBodies() throws Exception {
        mockMvc.perform(get("/api/claims/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.remaining").doesNotExist());
    }
}
