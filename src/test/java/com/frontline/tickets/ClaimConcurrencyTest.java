package com.frontline.tickets;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.dto.ClaimResponse;
import com.frontline.tickets.exception.RequestInProgressException;
import com.frontline.tickets.exception.SoldOutException;
import com.frontline.tickets.model.ClaimStatus;
import com.frontline.tickets.repository.ClaimRepository;
import com.frontline.tickets.service.ClaimOutcome;
import com.frontline.tickets.service.ClaimService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// Calls the service from many threads at once, because MockMvc runs requests one after another.
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimConcurrencyTest {

    private static final long EVENT_ID = 2L;
    private static final long CONFERENCE_PASS_ID = 3L;
    private static final int CONFERENCE_PASS_CAPACITY = 5;
    private static final int BUYERS = 20;

    @Autowired
    private ClaimService claimService;

    // A spy is the real repository, but lets one test slow down saving to widen a race.
    @MockitoSpyBean
    private ClaimRepository claimRepository;

    @Test
    void manyBuyersRacingForFewTicketsGetExactlyTheCapacity() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(BUYERS);
        CountDownLatch startTogether = new CountDownLatch(1);
        AtomicInteger issued = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        List<Future<?>> buyers = new ArrayList<>();

        for (int i = 0; i < BUYERS; i++) {
            ClaimRequest request = new ClaimRequest(CONFERENCE_PASS_ID, 1, "Buyer " + i);
            String idempotencyKey = "buyer-" + i;
            buyers.add(pool.submit(() -> {
                startTogether.await();
                try {
                    claimService.create(EVENT_ID, idempotencyKey, request);
                    issued.incrementAndGet();
                } catch (SoldOutException e) {
                    soldOut.incrementAndGet();
                }
                return null;
            }));
        }
        startTogether.countDown();
        for (Future<?> buyer : buyers) {
            buyer.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(issued.get()).isEqualTo(CONFERENCE_PASS_CAPACITY);
        assertThat(soldOut.get()).isEqualTo(BUYERS - CONFERENCE_PASS_CAPACITY);
        assertThat(claimRepository.claimedQuantity(CONFERENCE_PASS_ID)).isEqualTo(CONFERENCE_PASS_CAPACITY);
    }

    @Test
    void cancellationsRacingClaimsNeverLeaveTheCountWrong() throws Exception {
        List<Long> soldOutClaims = new ArrayList<>();
        for (int i = 0; i < CONFERENCE_PASS_CAPACITY; i++) {
            ClaimRequest request = new ClaimRequest(CONFERENCE_PASS_ID, 1, "First buyer " + i);
            soldOutClaims.add(claimService.create(EVENT_ID, "first-" + i, request).claim().id());
        }
        ExecutorService pool = Executors.newFixedThreadPool(CONFERENCE_PASS_CAPACITY + BUYERS);
        CountDownLatch startTogether = new CountDownLatch(1);
        AtomicInteger issued = new AtomicInteger();
        List<Future<?>> tasks = new ArrayList<>();

        for (Long claimId : soldOutClaims) {
            tasks.add(pool.submit(() -> {
                startTogether.await();
                return claimService.cancel(claimId);
            }));
        }
        for (int i = 0; i < BUYERS; i++) {
            ClaimRequest request = new ClaimRequest(CONFERENCE_PASS_ID, 1, "Second buyer " + i);
            String idempotencyKey = "second-" + i;
            tasks.add(pool.submit(() -> {
                startTogether.await();
                try {
                    claimService.create(EVENT_ID, idempotencyKey, request);
                    issued.incrementAndGet();
                } catch (SoldOutException e) {
                    // Expected for buyers who arrive before enough tickets are returned.
                }
                return null;
            }));
        }
        startTogether.countDown();
        for (Future<?> task : tasks) {
            task.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        // Every first claim was cancelled, so only the second buyers' claims count.
        assertThat(issued.get()).isBetween(0, CONFERENCE_PASS_CAPACITY);
        assertThat(claimRepository.claimedQuantity(CONFERENCE_PASS_ID)).isEqualTo(issued.get());
    }

    @Test
    void oneClaimCancelledManyTimesAtOnceIsCancelledOnce() throws Exception {
        ClaimRequest request = new ClaimRequest(CONFERENCE_PASS_ID, 1, "Ama Mensah");
        Long claimId = claimService.create(EVENT_ID, "ama-claim-001", request).claim().id();
        // Saving a cancellation takes 50 ms, so without the lock every caller would read the claim
        // as CONFIRMED before the first save lands, and each would cancel it again.
        doAnswer(invocation -> {
            Thread.sleep(50);
            return invocation.callRealMethod();
        }).when(claimRepository).save(argThat(claim -> claim.getStatus() == ClaimStatus.CANCELLED));
        ExecutorService pool = Executors.newFixedThreadPool(BUYERS);
        CountDownLatch startTogether = new CountDownLatch(1);
        List<Future<ClaimResponse>> cancellations = new ArrayList<>();

        for (int i = 0; i < BUYERS; i++) {
            cancellations.add(pool.submit(() -> {
                startTogether.await();
                return claimService.cancel(claimId);
            }));
        }
        startTogether.countDown();
        Set<Instant> cancelledAt = new HashSet<>();
        for (Future<ClaimResponse> cancellation : cancellations) {
            cancelledAt.add(cancellation.get(10, TimeUnit.SECONDS).cancelledAt());
        }
        pool.shutdown();

        verify(claimRepository, times(1)).save(argThat(claim -> claim.getStatus() == ClaimStatus.CANCELLED));
        // Every caller sees the one cancellation that happened, not a later overwrite of it.
        assertThat(cancelledAt).containsExactly(claimService.get(claimId).cancelledAt());
    }

    @Test
    void oneRequestSentManyTimesAtOnceWithOneKeyMakesExactlyOneClaim() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(BUYERS);
        CountDownLatch startTogether = new CountDownLatch(1);
        AtomicInteger issued = new AtomicInteger();
        AtomicInteger replayed = new AtomicInteger();
        AtomicInteger inProgress = new AtomicInteger();
        List<Future<?>> retries = new ArrayList<>();
        ClaimRequest request = new ClaimRequest(CONFERENCE_PASS_ID, 1, "Ama Mensah");

        for (int i = 0; i < BUYERS; i++) {
            retries.add(pool.submit(() -> {
                startTogether.await();
                try {
                    ClaimOutcome outcome = claimService.create(EVENT_ID, "ama-claim-001", request);
                    (outcome.replayed() ? replayed : issued).incrementAndGet();
                } catch (RequestInProgressException e) {
                    inProgress.incrementAndGet();
                }
                return null;
            }));
        }
        startTogether.countDown();
        for (Future<?> retry : retries) {
            retry.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(issued.get()).isEqualTo(1);
        assertThat(replayed.get() + inProgress.get()).isEqualTo(BUYERS - 1);
        assertThat(claimRepository.findAll()).hasSize(1);
    }
}
