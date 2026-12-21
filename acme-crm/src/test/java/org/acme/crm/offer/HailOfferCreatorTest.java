package org.acme.crm.offer;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.crm.policy.ActivePolicies;
import org.acme.crm.policy.PolicyFacts;
import org.acme.crm.policy.ProductType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests that the offer creator never turns a missing fact into a value for the offer writer.
 */
@QuarkusTest
class HailOfferCreatorTest {

    private static final String POLICY = "CAR-TEST-1";
    private static final String CUSTOMER = "C-TEST-1";

    @Inject
    HailOfferEligibility eligibility;

    @Test
    void ac1_missingYearsAsCustomerStoresNoOfferAndSkipsTheWriter() {
        RecordingWriter writer = new RecordingWriter();
        UUID claimId = UUID.randomUUID();

        boolean stored = propose(new Policies(OptionalInt.empty(), OptionalInt.of(5)), writer, claimId);

        assertThat(stored).isFalse();
        assertThat(writer.facts).isEmpty();
        assertThat(offersOf(claimId)).isEmpty();
    }

    @Test
    void ac2_missingMonthsBeforeRenewalStoresNoOfferAndSkipsTheWriter() {
        RecordingWriter writer = new RecordingWriter();
        UUID claimId = UUID.randomUUID();

        boolean stored = propose(new Policies(OptionalInt.of(3), OptionalInt.empty()), writer, claimId);

        assertThat(stored).isFalse();
        assertThat(writer.facts).isEmpty();
        assertThat(offersOf(claimId)).isEmpty();
    }

    @Test
    void ac3_knownValuesStoreTheOfferWithTheRealValuesInTheFacts() {
        RecordingWriter writer = new RecordingWriter();
        UUID claimId = UUID.randomUUID();

        boolean stored = propose(new Policies(OptionalInt.of(3), OptionalInt.of(5)), writer, claimId);

        assertThat(stored).isTrue();
        assertThat(writer.facts).containsExactly(new OfferFacts(ProductType.CAR, 3, 5));
        assertThat(offersOf(claimId)).hasSize(1);
    }

    @Test
    void ac1_activeTransactionFailsWithAClearErrorAndSkipsTheWriter() {
        RecordingWriter writer = new RecordingWriter();
        UUID claimId = UUID.randomUUID();
        HailOfferCreator creator = new HailOfferCreator(
                new Policies(OptionalInt.of(3), OptionalInt.of(5)), eligibility, writer);

        assertThatThrownBy(() -> QuarkusTransaction.requiringNew()
                .run(() -> creator.proposeIfEligible(CUSTOMER, claimId, POLICY, IncidentType.HAIL)))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("proposeIfEligible must be called with no transaction open");
        assertThat(writer.facts).isEmpty();
        assertThat(offersOf(claimId)).isEmpty();
    }

    private boolean propose(Policies policies, RecordingWriter writer, UUID claimId) {
        HailOfferCreator creator = new HailOfferCreator(policies, eligibility, writer);
        return creator.proposeIfEligible(CUSTOMER, claimId, POLICY, IncidentType.HAIL);
    }

    private static List<HailOfferEntity> offersOf(UUID claimId) {
        return QuarkusTransaction.requiringNew().call(() -> HailOfferEntity.listByClaimId(claimId));
    }

    private record Policies(OptionalInt years, OptionalInt months) implements ActivePolicies {

        @Override
        public int countActive(String customerId) {
            return 1;
        }

        @Override
        public Optional<PolicyFacts> findFacts(String policyNumber) {
            return Optional.of(new PolicyFacts(ProductType.CAR, List.of(), LocalDate.of(2020, 1, 1),
                    LocalDate.of(2099, 12, 31)));
        }

        @Override
        public OptionalInt monthsBeforeRenewal(String policyNumber) {
            return months;
        }

        @Override
        public OptionalInt yearsAsCustomer(String customerId) {
            return years;
        }
    }

    private static final class RecordingWriter implements HailOfferWriter {

        private final List<OfferFacts> facts = new ArrayList<>();

        @Override
        public HailOffer write(OfferFacts offerFacts, String auditSubject) {
            facts.add(offerFacts);
            return new HailOffer("Add hail protection.", "Hail claim approved on a car policy without the option.");
        }
    }
}
