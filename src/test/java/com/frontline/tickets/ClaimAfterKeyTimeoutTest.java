package com.frontline.tickets;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.repository.ClaimRepository;
import com.frontline.tickets.service.ClaimOutcome;
import com.frontline.tickets.service.ClaimService;
import com.frontline.tickets.service.IdempotencyKeyStore;
import com.frontline.tickets.service.TicketTypeLocks;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

// A request that hangs past the timeout loses its key to the clean-up. If its retry then claims,
// the hung request must replay that claim when it wakes up, not make a second one.
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimAfterKeyTimeoutTest {

    private static final String KEY = "ama-claim-001";

    @Autowired
    private ClaimService claimService;

    @Autowired
    private ClaimRepository claimRepository;

    @Autowired
    private IdempotencyKeyStore keys;

    @Autowired
    private Clock clock;

    // A spy is the real lock, but lets the test hold the first request just before it locks.
    @MockitoSpyBean
    private TicketTypeLocks locks;

    @Test
    void aHungRequestThatWakesAfterItsRetryClaimedReplaysThatClaim() throws Exception {
        ClaimRequest request = new ClaimRequest(2L, 2, "Ama Mensah");
        CountDownLatch firstReachedLock = new CountDownLatch(1);
        CountDownLatch firstMayGoOn = new CountDownLatch(1);
        AtomicBoolean firstCall = new AtomicBoolean(true);
        doAnswer(invocation -> {
            if (firstCall.getAndSet(false)) {
                firstReachedLock.countDown();
                firstMayGoOn.await(10, TimeUnit.SECONDS);
            }
            return invocation.callRealMethod();
        }).when(locks).withLock(any(), any());
        ExecutorService hungRequest = Executors.newSingleThreadExecutor();

        try {
            Future<ClaimOutcome> first = hungRequest.submit(() -> claimService.create(1L, KEY, request));
            assertThat(firstReachedLock.await(10, TimeUnit.SECONDS)).isTrue();

            // Stands in for the clean-up running once the first request has been in progress too long.
            assertThat(keys.releaseStuckSince(Instant.now(clock).plusSeconds(1))).isEqualTo(1);
            ClaimOutcome retry = claimService.create(1L, KEY, request);
            assertThat(retry.replayed()).isFalse();

            firstMayGoOn.countDown();
            ClaimOutcome woken = first.get(10, TimeUnit.SECONDS);
            assertThat(woken.replayed()).isTrue();
            assertThat(woken.claim()).isEqualTo(retry.claim());
        } finally {
            // Never leave the first request waiting, even when an assertion above fails.
            firstMayGoOn.countDown();
            hungRequest.shutdown();
        }

        assertThat(claimRepository.findAll()).hasSize(1);
    }
}
