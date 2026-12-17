package com.frontline.tickets;

import com.frontline.tickets.dto.ClaimRequest;
import com.frontline.tickets.model.Claim;
import com.frontline.tickets.repository.ClaimRepository;
import com.frontline.tickets.service.ClaimOutcome;
import com.frontline.tickets.service.ClaimService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

// An unexpected failure after the key is reserved must not leave the key stuck "in progress".
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimKeyReleaseTest {

    @Autowired
    private ClaimService claimService;

    @MockitoSpyBean
    private ClaimRepository claimRepository;

    @Test
    void anUnexpectedFailureReleasesTheKeySoTheRetrySucceeds() {
        ClaimRequest request = new ClaimRequest(2L, 1, "Ama Mensah");
        doThrow(new IllegalStateException("storage unavailable"))
                .doCallRealMethod()
                .when(claimRepository).save(any(Claim.class));

        assertThatThrownBy(() -> claimService.create(1L, "ama-claim-001", request))
                .isInstanceOf(IllegalStateException.class);

        ClaimOutcome retry = claimService.create(1L, "ama-claim-001", request);
        assertThat(retry.replayed()).isFalse();
        assertThat(claimRepository.findAll()).hasSize(1);
    }
}
