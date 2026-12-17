package com.frontline.tickets;

import com.frontline.tickets.config.IdempotencyProperties;
import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.exception.RequestInProgressException;
import com.frontline.tickets.model.ClaimStatus;
import com.frontline.tickets.service.ClaimFingerprint;
import com.frontline.tickets.service.IdempotencyKeyStore;
import com.frontline.tickets.service.StuckKeyCleanup;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Plain unit tests: fixed clocks stand in for waiting, so no test sleeps.
class StuckKeyCleanupTest {

    private static final Instant RESERVED_AT = Instant.parse("2026-12-17T10:00:00Z");
    private static final String KEY = "ama-claim-001";
    private static final ClaimFingerprint REQUEST = new ClaimFingerprint(1L, 2L, 2, "Ama Mensah");

    private final IdempotencyKeyStore keys = new IdempotencyKeyStore(clockAt(RESERVED_AT));

    private static Clock clockAt(Instant instant) {
        return Clock.fixed(instant, ZoneOffset.UTC);
    }

    private void runCleanupAt(Instant now) {
        IdempotencyProperties oneMinute = new IdempotencyProperties(Duration.ofMinutes(1));
        new StuckKeyCleanup(keys, oneMinute, clockAt(now)).releaseStuckKeys();
    }

    private static ClaimResponse claimOfTwoEarlyBirds() {
        return new ClaimResponse(1L, 1L, "Highlife Night", 2L, "Early bird", new BigDecimal("100.00"), 2,
                new BigDecimal("200.00"), "Ama Mensah", ClaimStatus.CONFIRMED, RESERVED_AT, null);
    }

    @Test
    void keepsAKeyThatHasBeenInProgressForLessThanTheTimeout() {
        keys.reserve(KEY, REQUEST);

        runCleanupAt(RESERVED_AT.plusSeconds(59));

        assertThatThrownBy(() -> keys.reserve(KEY, REQUEST)).isInstanceOf(RequestInProgressException.class);
    }

    @Test
    void keepsAKeyAtExactlyTheTimeout() {
        keys.reserve(KEY, REQUEST);

        runCleanupAt(RESERVED_AT.plusSeconds(60));

        assertThatThrownBy(() -> keys.reserve(KEY, REQUEST)).isInstanceOf(RequestInProgressException.class);
    }

    @Test
    void freesAKeyStuckInProgressForLongerThanTheTimeout() {
        keys.reserve(KEY, REQUEST);

        runCleanupAt(RESERVED_AT.plusSeconds(61));

        assertThat(keys.reserve(KEY, REQUEST)).isEmpty();
    }

    @Test
    void neverFreesAKeyThatMadeAClaim() {
        keys.reserve(KEY, REQUEST);
        ClaimResponse claim = claimOfTwoEarlyBirds();
        keys.complete(KEY, REQUEST, claim);

        runCleanupAt(RESERVED_AT.plus(Duration.ofDays(30)));

        assertThat(keys.reserve(KEY, REQUEST)).contains(claim);
    }

    @Test
    void countsOnlyTheKeysItFrees() {
        keys.reserve("stuck-1", REQUEST);
        keys.reserve("stuck-2", REQUEST);
        keys.reserve(KEY, REQUEST);
        keys.complete(KEY, REQUEST, claimOfTwoEarlyBirds());

        assertThat(keys.releaseStuckSince(RESERVED_AT.plusSeconds(1))).isEqualTo(2);
    }
}
