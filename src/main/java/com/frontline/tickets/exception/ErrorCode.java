package com.frontline.tickets.exception;

/**
 * Machine-readable reason sent with errors whose status code has more than one meaning,
 * so clients can act on it without parsing the message text.
 */
public enum ErrorCode {
    SOLD_OUT,
    REQUEST_IN_PROGRESS,
    TICKET_TYPE_NOT_IN_EVENT,
    IDEMPOTENCY_KEY_REUSED
}
