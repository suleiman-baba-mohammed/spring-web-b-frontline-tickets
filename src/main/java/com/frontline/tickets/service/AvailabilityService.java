package com.frontline.tickets.service;

import com.frontline.tickets.dto.AvailabilityResponse;
import com.frontline.tickets.dto.TicketTypeResponse;
import com.frontline.tickets.repository.ClaimRepository;
import org.springframework.stereotype.Service;

@Service
public class AvailabilityService {

    private final TicketTypeService ticketTypes;
    private final ClaimRepository claims;

    public AvailabilityService(TicketTypeService ticketTypes, ClaimRepository claims) {
        this.ticketTypes = ticketTypes;
        this.claims = claims;
    }

    /**
     * A snapshot for display only: a claim made a moment later may change it. Claiming checks
     * capacity again under the lock, so a stale snapshot can never cause overselling.
     */
    public AvailabilityResponse get(Long eventId, Long ticketTypeId) {
        TicketTypeResponse ticketType = ticketTypes.get(eventId, ticketTypeId);
        int claimed = claims.claimedQuantity(ticketTypeId);
        int remaining = Math.max(0, ticketType.capacity() - claimed);
        return new AvailabilityResponse(ticketTypeId, ticketType.capacity(), claimed, remaining);
    }
}
