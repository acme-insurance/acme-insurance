package org.acme.api.claims;

import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentResponseTypesTest {

    @Test
    void ac3StatusAndRejectionReasonAreTypedWithTheApiEnums() {
        RecordComponent[] components = PaymentResponse.class.getRecordComponents();

        assertThat(Arrays.stream(components).filter(c -> c.getName().equals("status")).findFirst().orElseThrow()
                .getType()).isEqualTo(PaymentStatus.class);
        assertThat(Arrays.stream(components).filter(c -> c.getName().equals("rejectionReason")).findFirst()
                .orElseThrow().getType()).isEqualTo(RejectionReason.class);
    }
}
