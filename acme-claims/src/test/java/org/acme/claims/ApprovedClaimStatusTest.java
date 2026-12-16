package org.acme.claims;

import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApprovedClaimStatusTest {

    @Test
    void ac1AcceptsApproved() {
        assertThatCode(() -> ApprovedClaimStatus.assertApprovedOrPaid(ClaimStatus.APPROVED)).doesNotThrowAnyException();
    }

    @Test
    void ac1AcceptsPaid() {
        assertThatCode(() -> ApprovedClaimStatus.assertApprovedOrPaid(ClaimStatus.PAID)).doesNotThrowAnyException();
    }

    @Test
    void ac1RejectsAnyOtherStatus() {
        for (ClaimStatus status : ClaimStatus.values()) {
            if (status == ClaimStatus.APPROVED || status == ClaimStatus.PAID) {
                continue;
            }
            assertThatThrownBy(() -> ApprovedClaimStatus.assertApprovedOrPaid(status))
                    .isInstanceOf(AssertionError.class);
        }
    }
}
