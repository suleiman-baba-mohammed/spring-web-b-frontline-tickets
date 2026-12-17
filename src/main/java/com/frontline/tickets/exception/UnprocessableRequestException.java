package com.frontline.tickets.exception;

import java.util.Map;

/**
 * A well-formed request whose values cannot be acted on, such as a ticket type that does
 * not belong to the event in the URL. Answered with 422.
 */
public abstract class UnprocessableRequestException extends RuntimeException {

    private final ErrorCode code;
    private final Map<String, String> fields;

    protected UnprocessableRequestException(String message, ErrorCode code, Map<String, String> fields) {
        super(message);
        this.code = code;
        this.fields = Map.copyOf(fields);
    }

    public ErrorCode getCode() { return code; }
    public Map<String, String> getFields() { return fields; }
}
