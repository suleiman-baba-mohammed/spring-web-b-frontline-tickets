package com.frontline.tickets.controller;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.service.ClaimOutcome;
import com.frontline.tickets.service.ClaimService;
import com.frontline.tickets.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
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

    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final ClaimService service;

    public ClaimController(ClaimService service) { this.service = service; }

    @PostMapping("/events/{eventId}/claims")
    @Operation(summary = "Claim tickets of one ticket type for an event")
    @ApiResponse(responseCode = "201", description = "Claim issued, or the original response replayed for a retry "
            + "(then with Idempotent-Replayed: true); Location points to /api/claims/{id}",
            headers = @Header(name = REPLAYED_HEADER, description = "true when this is a replay of an earlier claim"))
    @ApiResponse(responseCode = "400", description = "Invalid body, missing or invalid Idempotency-Key, or quantity "
            + "above the maximum; one entry per field",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Not enough tickets left (SOLD_OUT, with remaining), or a "
            + "request with this key is still being processed (REQUEST_IN_PROGRESS)",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "422", description = "Ticket type is not part of this event "
            + "(TICKET_TYPE_NOT_IN_EVENT), or the key was already used for a different request "
            + "(IDEMPOTENCY_KEY_REUSED)",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<ClaimResponse> create(
            @PathVariable Long eventId,
            // Not required here, so a missing key is answered with the same 400 field detail as other errors.
            @Parameter(required = true, description = "Chosen by the client, unique per claim (a UUID); "
                    + "at most 255 characters. Send the same key when retrying.")
            @RequestHeader(name = ClaimService.IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody ClaimRequest request) {
        ClaimOutcome outcome = service.create(eventId, idempotencyKey, request);
        // A claim's own address is /api/claims/{id}, not under the event, so build from the context path.
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/claims/{id}").buildAndExpand(outcome.claim().id()).toUri();
        ResponseEntity.BodyBuilder response = ResponseEntity.created(location);
        if (outcome.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(outcome.claim());
    }

    @GetMapping("/events/{eventId}/claims")
    @Operation(summary = "List an event's claims, cancelled ones included")
    @ApiResponse(responseCode = "200", description = "The event's claims")
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<ClaimResponse> listForEvent(@PathVariable Long eventId) { return service.listForEvent(eventId); }

    @GetMapping("/claims")
    @Operation(summary = "List all claims, or one buyer's claims (name matched ignoring case and outer spaces)",
            description = "Shows buyer names. The API has no sign-in yet; once it does, this list is for event "
                    + "staff only.")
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

    @PostMapping("/claims/{claimId}/cancellation")
    @Operation(summary = "Cancel a claim, returning its tickets to sale",
            description = "Cancelling a claim that is already cancelled changes nothing and returns it as it is, "
                    + "so no Idempotency-Key is needed. To buy again after cancelling, send a new key.")
    @ApiResponse(responseCode = "200", description = "The claim, now CANCELLED")
    @ApiResponse(responseCode = "404", description = "Unknown claim",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ClaimResponse cancel(@PathVariable Long claimId) { return service.cancel(claimId); }
}
