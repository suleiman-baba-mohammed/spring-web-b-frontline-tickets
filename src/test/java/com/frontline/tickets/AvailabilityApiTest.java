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

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Sample data: ticket type 3 "Conference pass" of event 2 has capacity 5;
// ticket type 2 "Early bird" belongs to event 1.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AvailabilityApiTest {

    @Autowired
    private MockMvc mockMvc;

    private long claim(int quantity) throws Exception {
        String body = "{\"ticketTypeId\":3,\"quantity\":" + quantity + ",\"buyerName\":\"Ama Mensah\"}";
        String created = mockMvc.perform(post("/api/events/2/claims")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.id")).longValue();
    }

    private ResultActions availability(long eventId, long ticketTypeId) throws Exception {
        return mockMvc.perform(get("/api/events/" + eventId + "/ticket-types/" + ticketTypeId + "/availability"));
    }

    @Test
    void showsEveryTicketRemainingBeforeAnyClaim() throws Exception {
        availability(2, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketTypeId").value(3))
                .andExpect(jsonPath("$.capacity").value(5))
                .andExpect(jsonPath("$.claimed").value(0))
                .andExpect(jsonPath("$.remaining").value(5));
    }

    @Test
    void countsClaimedTickets() throws Exception {
        claim(2);
        claim(1);

        availability(2, 3)
                .andExpect(jsonPath("$.claimed").value(3))
                .andExpect(jsonPath("$.remaining").value(2));
    }

    @Test
    void showsZeroRemainingWhenSoldOut() throws Exception {
        claim(5);

        availability(2, 3)
                .andExpect(jsonPath("$.claimed").value(5))
                .andExpect(jsonPath("$.remaining").value(0));
    }

    @Test
    void givesCancelledTicketsBack() throws Exception {
        long id = claim(4);
        mockMvc.perform(post("/api/claims/" + id + "/cancellation")).andExpect(status().isOk());

        availability(2, 3)
                .andExpect(jsonPath("$.claimed").value(0))
                .andExpect(jsonPath("$.remaining").value(5));
    }

    @Test
    void showsMoreClaimedThanCapacityAfterACapacityCut() throws Exception {
        claim(4);
        mockMvc.perform(put("/api/events/2/ticket-types/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Conference pass\",\"price\":300.00,\"capacity\":2}"))
                .andExpect(status().isOk());

        availability(2, 3)
                .andExpect(jsonPath("$.capacity").value(2))
                .andExpect(jsonPath("$.claimed").value(4))
                .andExpect(jsonPath("$.remaining").value(0));
    }

    @Test
    void unknownEventIsNotFound() throws Exception {
        availability(99, 3)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Event 99 not found"));
    }

    @Test
    void ticketTypeOfAnotherEventIsNotFound() throws Exception {
        availability(1, 3)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ticket type 3 not found for event 1"));
    }

    @Test
    void unknownTicketTypeIsNotFound() throws Exception {
        availability(1, 99).andExpect(status().isNotFound());
    }
}
