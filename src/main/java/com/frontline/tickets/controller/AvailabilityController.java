package com.frontline.tickets.controller;

import com.frontline.tickets.dto.AvailabilityResponse;
import com.frontline.tickets.service.AvailabilityService;
import com.frontline.tickets.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Availability", description = "See how many tickets of a type are still on sale")
public class AvailabilityController {

    private final AvailabilityService service;

    public AvailabilityController(AvailabilityService service) { this.service = service; }

    @GetMapping("/api/events/{eventId}/ticket-types/{id}/availability")
    @Operation(summary = "How many tickets of a type are claimed and still on sale",
            description = "A snapshot for display. claimed can exceed capacity if capacity was cut after "
                    + "tickets were claimed; remaining is then 0.")
    @ApiResponse(responseCode = "200", description = "Capacity, claimed and remaining tickets")
    @ApiResponse(responseCode = "404", description = "Unknown event, or ticket type not in this event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public AvailabilityResponse get(@PathVariable Long eventId, @PathVariable Long id) {
        return service.get(eventId, id);
    }
}
