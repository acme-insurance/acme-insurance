package org.acme.audit;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.identity.SecurityOnProfile;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(SecurityOnProfile.class)
class AuditPersonOnTest {

    @Inject
    AuditLog auditLog;

    private static String recordAsDupont() {
        String subject = "claim-" + UUID.randomUUID();
        given().auth().preemptive().basic("dupont", "demo").post("/test/audit/{subject}", subject)
                .then().statusCode(204);
        return subject;
    }

    @Test
    void ac1EntryHoldsThePersonAndTheApplicationName() {
        String subject = recordAsDupont();

        assertThat(auditLog.entriesOf(subject)).singleElement().satisfies(entry -> {
            assertThat(entry.onBehalfOf()).isEqualTo("dupont");
            assertThat(entry.workload()).isEqualTo("acme-middleware");
        });
    }

    @Test
    void ac3ChangedPersonIsTheFault() {
        String subject = recordAsDupont();
        QuarkusTransaction.requiringNew().run(
                () -> AuditEntryEntity.listBySubject(subject).get(0).onBehalfOf = "marie");

        assertThat(auditLog.checkChain(subject).fault()).isPresent();
    }

    @Test
    void ac3ChangedWorkloadIsTheFault() {
        String subject = recordAsDupont();
        QuarkusTransaction.requiringNew().run(
                () -> AuditEntryEntity.listBySubject(subject).get(0).workload = "acme-pricing");

        assertThat(auditLog.checkChain(subject).fault()).isPresent();
    }
}
