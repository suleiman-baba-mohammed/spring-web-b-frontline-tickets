package com.frontline.tickets.exception;

import java.util.Map;

public class TicketTypeNotInEventException extends UnprocessableRequestException {

    private final Long eventId;
    private final Long ticketTypeId;

    public TicketTypeNotInEventException(Long eventId, Long ticketTypeId) {
        super("Ticket type " + ticketTypeId + " is not part of event " + eventId,
                ErrorCode.TICKET_TYPE_NOT_IN_EVENT,
                Map.of("ticketTypeId", "is not a ticket type of event " + eventId));
        this.eventId = eventId;
        this.ticketTypeId = ticketTypeId;
    }

    public Long getEventId() { return eventId; }
    public Long getTicketTypeId() { return ticketTypeId; }
}
