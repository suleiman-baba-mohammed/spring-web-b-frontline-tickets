package com.frontline.tickets.controller;

import com.frontline.tickets.dto.TicketTypeRequest;
import com.frontline.tickets.dto.TicketTypeResponse;
import com.frontline.tickets.service.TicketTypeService;
import com.frontline.tickets.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.oas.annotations.Operation;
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
@RequestMapping("/api/events/{eventId}/ticket-types")
@Tag(name = "Ticket types", description = "Manage the kinds of ticket an event sells, with price and capacity")
public class TicketTypeController {

    private final TicketTypeService service;

    public TicketTypeController(TicketTypeService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List an event's ticket types")
    @ApiResponse(responseCode = "200", description = "The event's ticket types")
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<TicketTypeResponse> list(@PathVariable Long eventId) { return service.listForEvent(eventId); }

    @GetMapping("/{id}")
    @Operation(summary = "Fetch one ticket type")
    @ApiResponse(responseCode = "200", description = "The ticket type")
    @ApiResponse(responseCode = "404", description = "Unknown event, or ticket type not in this event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public TicketTypeResponse get(@PathVariable Long eventId, @PathVariable Long id) { return service.get(eventId, id); }

    @PostMapping
    @Operation(summary = "Add a ticket type to an event")
    @ApiResponse(responseCode = "201", description = "Ticket type created; Location points to it",
            headers = @Header(name = "Location", description = "URL of the new ticket type"))
    @ApiResponse(responseCode = "400", description = "Invalid body, one entry per field",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<TicketTypeResponse> create(@PathVariable Long eventId,
                                                     @Valid @RequestBody TicketTypeRequest request) {
        TicketTypeResponse created = service.create(eventId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a ticket type's details",
            description = "Existing claims keep the name and price they were claimed at. Capacity may be cut "
                    + "below the tickets already claimed; those claims stay valid and no more are sold.")
    @ApiResponse(responseCode = "200", description = "The updated ticket type")
    @ApiResponse(responseCode = "400", description = "Invalid body, one entry per field",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown event, or ticket type not in this event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public TicketTypeResponse update(@PathVariable Long eventId, @PathVariable Long id,
                                     @Valid @RequestBody TicketTypeRequest request) {
        return service.update(eventId, id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a ticket type; its claims are kept")
    @ApiResponse(responseCode = "204", description = "Ticket type deleted")
    @ApiResponse(responseCode = "404", description = "Unknown event, or ticket type not in this event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> delete(@PathVariable Long eventId, @PathVariable Long id) {
        service.delete(eventId, id);
        return ResponseEntity.noContent().build();
    }
}
