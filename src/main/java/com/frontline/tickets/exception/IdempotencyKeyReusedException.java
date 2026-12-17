package com.frontline.tickets.exception;

import java.util.Map;

public class IdempotencyKeyReusedException extends UnprocessableRequestException {

    private final String idempotencyKey;

    public IdempotencyKeyReusedException(String idempotencyKey) {
        super("This Idempotency-Key was already used for a different request",
                ErrorCode.IDEMPOTENCY_KEY_REUSED,
                Map.of("Idempotency-Key", "was already used for a different request"));
        this.idempotencyKey = idempotencyKey;
    }

    public String getIdempotencyKey() { return idempotencyKey; }
}
