package com.frontline.tickets.exception;

public class SoldOutException extends ConflictException {

    private final int remaining;

    public SoldOutException(String ticketTypeName, int remaining) {
        super(describe(ticketTypeName, remaining), ErrorCode.SOLD_OUT);
        this.remaining = remaining;
    }

    public int getRemaining() { return remaining; }

    private static String describe(String ticketTypeName, int remaining) {
        if (remaining == 0) {
            return ticketTypeName + " is sold out";
        }
        return "Only " + remaining + (remaining == 1 ? " ticket" : " tickets") + " left for " + ticketTypeName;
    }
}
