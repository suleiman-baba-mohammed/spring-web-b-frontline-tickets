package com.frontline.tickets.service;

import com.frontline.tickets.config.IdempotencyProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * Frees Idempotency-Keys left "in progress" by a request that hung, so the buyer's retry is
 * not refused with 409 for ever. A request that fails normally frees its own key at once.
 */
@Component
public class StuckKeyCleanup {

    private static final Logger log = LoggerFactory.getLogger(StuckKeyCleanup.class);

    private final IdempotencyKeyStore keys;
    private final IdempotencyProperties properties;
    private final Clock clock;

    public StuckKeyCleanup(IdempotencyKeyStore keys, IdempotencyProperties properties, Clock clock) {
        this.keys = keys;
        this.properties = properties;
        this.clock = clock;
    }

    // fixedDelay: the next run starts this long after the previous one ends, so runs never overlap.
    @Scheduled(fixedDelayString = "${frontline.idempotency.cleanup-interval:30s}")
    public void releaseStuckKeys() {
        Instant cutOff = Instant.now(clock).minus(properties.inProgressTimeout());
        int released = keys.releaseStuckSince(cutOff);
        if (released > 0) {
            log.warn("Freed {} Idempotency-Key(s) reserved before {} that never made a claim", released, cutOff);
        }
    }
}
