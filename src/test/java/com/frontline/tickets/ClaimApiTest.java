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

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Sample data: event 1 "Highlife Night" has ticket types 1 (General admission, 150.00, 500)
// and 2 (Early bird, 100.00, 50); ticket type 3 belongs to event 2.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimApiTest {

    @Autowired
    private MockMvc mockMvc;

    private ResultActions claim(long eventId, long ticketTypeId, int quantity, String buyerName) throws Exception {
        String body = "{\"ticketTypeId\":" + ticketTypeId + ",\"quantity\":" + quantity
                + ",\"buyerName\":\"" + buyerName + "\"}";
        return mockMvc.perform(post("/api/events/" + eventId + "/claims")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void createsAClaimWithASnapshotOfNamesAndPrice() throws Exception {
        claim(1, 2, 3, "Ama Mensah")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/claims/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.eventName").value("Highlife Night"))
                .andExpect(jsonPath("$.ticketTypeName").value("Early bird"))
                .andExpect(jsonPath("$.unitPrice").value(100.00))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.totalPrice").value(300.00))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.claimedAt").exists())
                .andExpect(jsonPath("$.cancelledAt").value(nullValue()));
    }

    @Test
    void trimsTheBuyerName() throws Exception {
        claim(1, 2, 1, "  Ama Mensah ").andExpect(jsonPath("$.buyerName").value("Ama Mensah"));
    }

    @Test
    void keepsTheClaimedPriceAfterTheTicketTypeChanges() throws Exception {
        claim(1, 2, 2, "Ama Mensah");
        mockMvc.perform(put("/api/events/1/ticket-types/2").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Late bird\",\"price\":120.00,\"capacity\":50}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/claims/1"))
                .andExpect(jsonPath("$.ticketTypeName").value("Early bird"))
                .andExpect(jsonPath("$.unitPrice").value(100.00))
                .andExpect(jsonPath("$.totalPrice").value(200.00));
    }

    @Test
    void rejectsAnInvalidClaimWithFieldDetail() throws Exception {
        mockMvc.perform(post("/api/events/1/claims").header("Idempotency-Key", "ama-claim-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":0,\"buyerName\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.ticketTypeId").exists())
                .andExpect(jsonPath("$.fields.quantity").exists())
                .andExpect(jsonPath("$.fields.buyerName").exists());
    }

    @Test
    void reportsAMissingQuantityAsMissing() throws Exception {
        mockMvc.perform(post("/api/events/1/claims").header("Idempotency-Key", "ama-claim-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticketTypeId\":2,\"buyerName\":\"Ama Mensah\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.quantity").value("must not be null"));
    }

    @Test
    void refusesAClaimForAnUnknownEvent() throws Exception {
        claim(99, 2, 1, "Ama Mensah").andExpect(status().isNotFound());
    }

    @Test
    void refusesATicketTypeFromAnotherEventWith422() throws Exception {
        claim(1, 3, 1, "Ama Mensah")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TICKET_TYPE_NOT_IN_EVENT"))
                .andExpect(jsonPath("$.fields.ticketTypeId").exists());
    }

    @Test
    void refusesAnUnknownTicketTypeWith422() throws Exception {
        claim(1, 99, 1, "Ama Mensah")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TICKET_TYPE_NOT_IN_EVENT"));
    }

    @Test
    void readsAClaimById() throws Exception {
        claim(1, 2, 2, "Ama Mensah");
        mockMvc.perform(get("/api/claims/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buyerName").value("Ama Mensah"));
    }

    @Test
    void answersAnUnknownClaimWithTheExistingNotFoundShape() throws Exception {
        mockMvc.perform(get("/api/claims/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.fields").isEmpty())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void listsOnlyTheEventsClaims() throws Exception {
        claim(1, 2, 1, "Ama Mensah");
        claim(2, 3, 1, "Kofi Boateng");
        mockMvc.perform(get("/api/events/1/claims"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].buyerName").value("Ama Mensah"));
    }

    @Test
    void refusesToListClaimsOfAnUnknownEvent() throws Exception {
        mockMvc.perform(get("/api/events/99/claims")).andExpect(status().isNotFound());
    }

    @Test
    void listsAllClaims() throws Exception {
        claim(1, 2, 1, "Ama Mensah");
        claim(2, 3, 1, "Kofi Boateng");
        mockMvc.perform(get("/api/claims"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void findsABuyersClaimsIgnoringCaseAndOuterSpaces() throws Exception {
        claim(1, 2, 1, "Ama Mensah");
        claim(2, 3, 1, "Kofi Boateng");
        mockMvc.perform(get("/api/claims").param("buyerName", " ama MENSAH "))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].buyerName").value("Ama Mensah"));
    }

    @Test
    void stillFindsAClaimAfterItsEventIsDeleted() throws Exception {
        claim(1, 2, 1, "Ama Mensah");
        mockMvc.perform(delete("/api/events/1")).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/claims/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventName").value("Highlife Night"));
        mockMvc.perform(get("/api/claims").param("buyerName", "Ama Mensah"))
                .andExpect(jsonPath("$.length()").value(1));
    }
}
