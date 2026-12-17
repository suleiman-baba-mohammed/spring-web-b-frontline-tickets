package com.frontline.tickets.controller;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.service.ClaimService;
import com.frontline.tickets.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "Claims", description = "Claim tickets for an event and read the claim history")
public class ClaimController {

    private final ClaimService service;

    public ClaimController(ClaimService service) { this.service = service; }

    @PostMapping("/events/{eventId}/claims")
    @Operation(summary = "Claim tickets of one ticket type for an event")
    @ApiResponse(responseCode = "201", description = "Claim issued; Location points to /api/claims/{id}")
    @ApiResponse(responseCode = "400", description = "Invalid body or quantity above the maximum, one entry per field",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Not enough tickets left (SOLD_OUT, with remaining)",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422", description = "Ticket type is not part of this event (TICKET_TYPE_NOT_IN_EVENT)",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<ClaimResponse> create(@PathVariable Long eventId, @Valid @RequestBody ClaimRequest request) {
        ClaimResponse created = service.create(eventId, request);
        // A claim's own address is /api/claims/{id}, not under the event, so build from the context path.
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/claims/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/events/{eventId}/claims")
    @Operation(summary = "List an event's claims, cancelled ones included")
    @ApiResponse(responseCode = "200", description = "The event's claims")
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<ClaimResponse> listForEvent(@PathVariable Long eventId) { return service.listForEvent(eventId); }

    @GetMapping("/claims")
    @Operation(summary = "List all claims, or one buyer's claims (name matched ignoring case and outer spaces)")
    @ApiResponse(responseCode = "200", description = "The matching claims")
    public List<ClaimResponse> list(@RequestParam(required = false) String buyerName) {
        return service.list(buyerName);
    }

    @GetMapping("/claims/{claimId}")
    @Operation(summary = "Fetch one claim, even after its event or ticket type is deleted")
    @ApiResponse(responseCode = "200", description = "The claim")
    @ApiResponse(responseCode = "404", description = "Unknown claim",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ClaimResponse get(@PathVariable Long claimId) { return service.get(claimId); }
}
