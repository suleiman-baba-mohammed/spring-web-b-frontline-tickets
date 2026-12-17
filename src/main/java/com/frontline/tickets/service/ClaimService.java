package com.frontline.tickets.service;

import com.frontline.tickets.config.ClaimProperties;
import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.exception.InvalidFieldException;
import com.frontline.tickets.exception.NotFoundException;
import com.frontline.tickets.exception.SoldOutException;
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
    private final TicketTypeLocks locks;
    private final ClaimProperties properties;
    private final Clock clock;

    public ClaimService(ClaimRepository claims, EventService events, TicketTypeService ticketTypes,
                        TicketTypeLocks locks, ClaimProperties properties, Clock clock) {
        this.claims = claims;
        this.events = events;
        this.ticketTypes = ticketTypes;
        this.locks = locks;
        this.properties = properties;
        this.clock = clock;
    }

    public ClaimResponse create(Long eventId, ClaimRequest request) {
        requireWithinMaxQuantity(request.quantity());
        Event event = events.find(eventId);
        Long ticketTypeId = request.ticketTypeId();
        // Checked before locking, so an unknown id never gets a lock of its own.
        findTicketType(eventId, ticketTypeId);
        Claim saved = locks.withLock(ticketTypeId, () -> {
            // Read again inside the lock: a PUT may have changed capacity or price since the check above.
            TicketType ticketType = findTicketType(eventId, ticketTypeId);
            int remaining = Math.max(0, ticketType.getCapacity() - claims.claimedQuantity(ticketTypeId));
            if (request.quantity() > remaining) {
                throw new SoldOutException(ticketTypeId, ticketType.getName(), request.quantity(), remaining);
            }
            return claims.save(new Claim(null, eventId, event.getName(), ticketTypeId, ticketType.getName(),
                    ticketType.getPrice(), request.quantity(), request.buyerName().trim(), ClaimStatus.CONFIRMED,
                    Instant.now(clock), null));
        });
        return toResponse(saved);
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

    // The maximum comes from configuration, which Bean Validation annotations cannot read.
    private void requireWithinMaxQuantity(int quantity) {
        if (quantity > properties.maxQuantity()) {
            throw new InvalidFieldException("quantity", "must be less than or equal to " + properties.maxQuantity());
        }
    }

    private TicketType findTicketType(Long eventId, Long ticketTypeId) {
        return ticketTypes.findInEvent(eventId, ticketTypeId)
                .orElseThrow(() -> new TicketTypeNotInEventException(eventId, ticketTypeId));
    }

    static ClaimResponse toResponse(Claim c) {
        return new ClaimResponse(c.getId(), c.getEventId(), c.getEventName(), c.getTicketTypeId(),
                c.getTicketTypeName(), c.getUnitPrice(), c.getQuantity(), c.getTotalPrice(), c.getBuyerName(),
                c.getStatus(), c.getClaimedAt(), c.getCancelledAt());
    }
}
