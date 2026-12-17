package com.frontline.tickets.exception;

public class RequestInProgressException extends ConflictException {

    public RequestInProgressException() {
        super("A request with this Idempotency-Key is still being processed; retry shortly",
                ErrorCode.REQUEST_IN_PROGRESS);
    }
}
