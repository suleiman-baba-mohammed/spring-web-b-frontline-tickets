package com.frontline.tickets.exception;

public class RequestInProgressException extends ConflictException {

    private final String idempotencyKey;

    public RequestInProgressException(String idempotencyKey) {
        super("A request with this Idempotency-Key is still being processed; retry shortly",
                ErrorCode.REQUEST_IN_PROGRESS);
        this.idempotencyKey = idempotencyKey;
    }

    public String getIdempotencyKey() { return idempotencyKey; }
}
