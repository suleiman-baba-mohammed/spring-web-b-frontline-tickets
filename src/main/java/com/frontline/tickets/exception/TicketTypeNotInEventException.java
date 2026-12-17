package com.frontline.tickets.exception;

import java.util.Map;

public class TicketTypeNotInEventException extends UnprocessableRequestException {

    public TicketTypeNotInEventException(Long eventId, Long ticketTypeId) {
        super("Ticket type " + ticketTypeId + " is not part of event " + eventId,
                ErrorCode.TICKET_TYPE_NOT_IN_EVENT,
                Map.of("ticketTypeId", "is not a ticket type of event " + eventId));
    }
}
