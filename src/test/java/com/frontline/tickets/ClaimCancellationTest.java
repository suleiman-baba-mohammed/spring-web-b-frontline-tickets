package com.frontline.tickets;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Sample data: ticket type 3 "Conference pass" of event 2 has capacity 5;
// ticket type 2 "Early bird" belongs to event 1.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimCancellationTest {

    @Autowired
    private MockMvc mockMvc;

    private ResultActions claim(String key, long eventId, long ticketTypeId, int quantity) throws Exception {
        String body = "{\"ticketTypeId\":" + ticketTypeId + ",\"quantity\":" + quantity
                + ",\"buyerName\":\"Ama Mensah\"}";
        return mockMvc.perform(post("/api/events/" + eventId + "/claims").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long claimId(ResultActions created) throws Exception {
        String body = created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions cancel(long claimId) throws Exception {
        return mockMvc.perform(post("/api/claims/" + claimId + "/cancellation"));
    }

    @Test
    void cancellingReturnsTheTicketsToSale() throws Exception {
        long id = claimId(claim("ama-claim-001", 2, 3, 5));
        claim("kofi-claim-001", 2, 3, 1).andExpect(status().isConflict());

        cancel(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").value(notNullValue()))
                .andExpect(jsonPath("$.quantity").value(5));

        claim("kofi-claim-001", 2, 3, 5).andExpect(status().isCreated());
    }

    @Test
    void cancellingTwiceChangesNothing() throws Exception {
        long id = claimId(claim("ama-claim-001", 1, 2, 2));
        String first = cancel(id).andReturn().getResponse().getContentAsString();

        cancel(id)
                .andExpect(status().isOk())
                .andExpect(content().json(first));
    }

    @Test
    void cancellingAnUnknownClaimIsNotFound() throws Exception {
        cancel(99)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Claim 99 not found"));
    }

    @Test
    void cancelsAClaimWhoseTicketTypeWasDeleted() throws Exception {
        long id = claimId(claim("ama-claim-001", 1, 2, 2));
        mockMvc.perform(delete("/api/events/1/ticket-types/2")).andExpect(status().isNoContent());

        cancel(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.ticketTypeName").value("Early bird"));
    }

    @Test
    void keepsACancelledClaimInTheHistory() throws Exception {
        long id = claimId(claim("ama-claim-001", 1, 2, 2));
        cancel(id);

        mockMvc.perform(get("/api/claims/" + id)).andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(get("/api/events/1/claims")).andExpect(jsonPath("$[0].status").value("CANCELLED"));
    }

    @Test
    void aRetryAfterCancellingReplaysTheOriginalConfirmedResponse() throws Exception {
        long id = claimId(claim("ama-claim-001", 1, 2, 2));
        cancel(id);

        claim("ama-claim-001", 1, 2, 2)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mockMvc.perform(get("/api/claims")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void buyingAgainAfterCancellingNeedsANewKey() throws Exception {
        long id = claimId(claim("ama-claim-001", 2, 3, 5));
        cancel(id);

        claim("ama-claim-002", 2, 3, 5)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }
}
