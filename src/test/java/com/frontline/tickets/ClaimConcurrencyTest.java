package com.frontline.tickets;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.exception.SoldOutException;
import com.frontline.tickets.repository.ClaimRepository;
import com.frontline.tickets.service.ClaimService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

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

    @Autowired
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
            buyers.add(pool.submit(() -> {
                startTogether.await();
                try {
                    claimService.create(EVENT_ID, request);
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
}
