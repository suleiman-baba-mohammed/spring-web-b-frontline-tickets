package com.frontline.tickets.exception;

public class SoldOutException extends ConflictException {

    private final Long ticketTypeId;
    private final int requested;
    private final int remaining;

    public SoldOutException(Long ticketTypeId, String ticketTypeName, int requested, int remaining) {
        super(describe(ticketTypeName, remaining), ErrorCode.SOLD_OUT);
        this.ticketTypeId = ticketTypeId;
        this.requested = requested;
        this.remaining = remaining;
    }

    public Long getTicketTypeId() { return ticketTypeId; }
    public int getRequested() { return requested; }
    public int getRemaining() { return remaining; }

    private static String describe(String ticketTypeName, int remaining) {
        if (remaining == 0) {
            return ticketTypeName + " is sold out";
        }
        return "Only " + remaining + (remaining == 1 ? " ticket" : " tickets") + " left for " + ticketTypeName;
    }
}
