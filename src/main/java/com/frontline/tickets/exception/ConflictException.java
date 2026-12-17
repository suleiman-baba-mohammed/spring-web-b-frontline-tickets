package com.frontline.tickets.exception;

/**
 * A request that clashes with the current state, such as a sold-out ticket type.
 * Answered with 409; the code tells clients which clash it was.
 */
public abstract class ConflictException extends RuntimeException {

    private final ErrorCode code;

    protected ConflictException(String message, ErrorCode code) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() { return code; }
}
