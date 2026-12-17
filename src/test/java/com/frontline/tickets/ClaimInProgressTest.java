package com.frontline.tickets;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.model.Claim;
import com.frontline.tickets.repository.ClaimRepository;
import com.frontline.tickets.service.ClaimOutcome;
import com.frontline.tickets.service.ClaimService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// A retry that arrives while the first request is still saving must wait, not claim again.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimInProgressTest {

    private static final String KEY = "ama-claim-001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClaimService claimService;

    // A spy is the real repository, but lets the test hold the first request mid-save.
    @MockitoSpyBean
    private ClaimRepository claimRepository;

    private ResultActions retry() throws Exception {
        return mockMvc.perform(post("/api/events/1/claims").header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ticketTypeId\":2,\"quantity\":2,\"buyerName\":\"Ama Mensah\"}"));
    }

    @Test
    void aRetryWhileTheFirstRequestIsSavingIsTold409RequestInProgress() throws Exception {
        CountDownLatch saveStarted = new CountDownLatch(1);
        CountDownLatch saveMayFinish = new CountDownLatch(1);
        doAnswer(invocation -> {
            saveStarted.countDown();
            saveMayFinish.await(10, TimeUnit.SECONDS);
            return invocation.callRealMethod();
        }).when(claimRepository).save(any(Claim.class));
        ExecutorService firstRequest = Executors.newSingleThreadExecutor();

        try {
            Future<ClaimOutcome> first = firstRequest.submit(() ->
                    claimService.create(1L, KEY, new ClaimRequest(2L, 2, "Ama Mensah")));
            assertThat(saveStarted.await(10, TimeUnit.SECONDS)).isTrue();

            retry()
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("REQUEST_IN_PROGRESS"))
                    .andExpect(jsonPath("$.remaining").doesNotExist());

            saveMayFinish.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS).replayed()).isFalse();
        } finally {
            // Never leave the first request waiting, even when an assertion above fails.
            saveMayFinish.countDown();
            firstRequest.shutdown();
        }

        retry()
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"));
        assertThat(claimRepository.findAll()).hasSize(1);
    }
}
