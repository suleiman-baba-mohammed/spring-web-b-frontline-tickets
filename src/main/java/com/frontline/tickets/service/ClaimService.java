package com.frontline.tickets.service;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.exception.NotFoundException;
import com.frontline.tickets.exception.TicketTypeNotInEventException;
import com.frontline.tickets.model.Claim;
import com.frontline.tickets.model.ClaimStatus;
import com.frontline.tickets.model.Event;
import com.frontline.tickets.model.TicketType;
import com.frontline.tickets.repository.ClaimRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final EventService events;
    private final TicketTypeService ticketTypes;
    private final Clock clock;

    public ClaimService(ClaimRepository claims, EventService events, TicketTypeService ticketTypes, Clock clock) {
        this.claims = claims;
        this.events = events;
        this.ticketTypes = ticketTypes;
        this.clock = clock;
    }

    public ClaimResponse create(Long eventId, ClaimRequest request) {
        Event event = events.find(eventId);
        TicketType ticketType = ticketTypes.findInEvent(eventId, request.ticketTypeId())
                .orElseThrow(() -> new TicketTypeNotInEventException(eventId, request.ticketTypeId()));
        Claim claim = new Claim(null, eventId, event.getName(), ticketType.getId(), ticketType.getName(),
                ticketType.getPrice(), request.quantity(), request.buyerName().trim(), ClaimStatus.CONFIRMED,
                Instant.now(clock), null);
        return toResponse(claims.save(claim));
    }

    public ClaimResponse get(Long claimId) {
        return claims.findById(claimId)
                .map(ClaimService::toResponse)
                .orElseThrow(() -> new NotFoundException("Claim " + claimId + " not found"));
    }

    public List<ClaimResponse> listForEvent(Long eventId) {
        events.find(eventId);
        return claims.findByEventId(eventId).stream().map(ClaimService::toResponse).toList();
    }

    // A blank filter means no filter, so "?buyerName=" behaves like listing every claim.
    public List<ClaimResponse> list(String buyerName) {
        List<Claim> found = buyerName == null || buyerName.isBlank()
                ? claims.findAll()
                : claims.findByBuyerNameIgnoringCase(buyerName.trim());
        return found.stream().map(ClaimService::toResponse).toList();
    }

    static ClaimResponse toResponse(Claim c) {
        return new ClaimResponse(c.getId(), c.getEventId(), c.getEventName(), c.getTicketTypeId(),
                c.getTicketTypeName(), c.getUnitPrice(), c.getQuantity(), c.getTotalPrice(), c.getBuyerName(),
                c.getStatus(), c.getClaimedAt(), c.getCancelledAt());
    }
}
