package com.frontline.tickets.controller;

import com.frontline.tickets.dto.EventRequest;
import com.frontline.tickets.dto.EventResponse;
import com.frontline.tickets.service.EventService;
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
@RequestMapping("/api/events")
@Tag(name = "Events", description = "Create and manage events")
public class EventController {

    private final EventService service;

    public EventController(EventService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List all events")
    @ApiResponse(responseCode = "200", description = "All events")
    public List<EventResponse> list() { return service.list(); }

    @GetMapping("/{id}")
    @Operation(summary = "Fetch one event")
    @ApiResponse(responseCode = "200", description = "The event")
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public EventResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping
    @Operation(summary = "Create an event")
    @ApiResponse(responseCode = "201", description = "Event created; Location points to it",
            headers = @Header(name = "Location", description = "URL of the new event"))
    @ApiResponse(responseCode = "400", description = "Invalid body, one entry per field",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<EventResponse> create(@Valid @RequestBody EventRequest request) {
        EventResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace an event's details")
    @ApiResponse(responseCode = "200", description = "The updated event")
    @ApiResponse(responseCode = "400", description = "Invalid body, one entry per field",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public EventResponse update(@PathVariable Long id, @Valid @RequestBody EventRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an event; its claims are kept")
    @ApiResponse(responseCode = "204", description = "Event deleted")
    @ApiResponse(responseCode = "404", description = "Unknown event",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
