package com.frontline.tickets.exception;

import java.util.Map;

public class IdempotencyKeyReusedException extends UnprocessableRequestException {

    public IdempotencyKeyReusedException() {
        super("This Idempotency-Key was already used for a different request",
                ErrorCode.IDEMPOTENCY_KEY_REUSED,
                Map.of("Idempotency-Key", "was already used for a different request"));
    }
}
