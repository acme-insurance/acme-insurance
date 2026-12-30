package org.acme.crm.offer;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.crm.policy.ActivePolicies;
import org.acme.crm.policy.FakeActivePolicies;
import org.acme.crm.policy.PolicyFacts;
import org.acme.crm.policy.ProductType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests that the offer creator never turns a missing fact into a value for the offer agent.
 */
@QuarkusTest
class HailOfferCreatorTest {

    private static final String POLICY = "CAR-TEST-1";
    private static final String CUSTOMER = "C-TEST-1";

    @Inject
    HailOfferEligibility eligibility;

    @Inject
    ObjectMapper mapper;

    @Test
    void ac1_missingYearsAsCustomerStoresNoOfferAndSkipsTheAgent() {
        RecordingAgent agent = new RecordingAgent();
        UUID claimId = UUID.randomUUID();

        boolean stored = propose(new Policies(OptionalInt.empty(), OptionalInt.of(5)), agent, claimId);

        assertThat(stored).isFalse();
        assertThat(agent.facts).isEmpty();
        assertThat(offersOf(claimId)).isEmpty();
    }

    @Test
    void ac2_missingMonthsBeforeRenewalStoresNoOfferAndSkipsTheAgent() {
        RecordingAgent agent = new RecordingAgent();
        UUID claimId = UUID.randomUUID();

        boolean stored = propose(new Policies(OptionalInt.of(3), OptionalInt.empty()), agent, claimId);

        assertThat(stored).isFalse();
        assertThat(agent.facts).isEmpty();
        assertThat(offersOf(claimId)).isEmpty();
    }

    @Test
    void ac3_knownValuesStoreTheOfferWithTheRealValuesInTheFacts() {
        RecordingAgent agent = new RecordingAgent();
        UUID claimId = UUID.randomUUID();

        boolean stored = propose(new Policies(OptionalInt.of(3), OptionalInt.of(5)), agent, claimId);

        assertThat(stored).isTrue();
        assertThat(agent.facts).containsExactly(new OfferFacts(ProductType.CAR, 3, 5));
        assertThat(offersOf(claimId)).hasSize(1);
    }

    @Test
    void ac3_marieGetsTheYearsSinceHerCustomerSinceDateInTheFacts() {
        RecordingAgent agent = new RecordingAgent();
        UUID claimId = UUID.randomUUID();
        Clock clock = Clock.fixed(Instant.parse("2026-12-30T10:00:00Z"), ZoneOffset.UTC);
        ActivePolicies policies = new FakeActivePolicies(() -> "sample/policies.json", mapper, clock);
        HailOfferCreator creator = new HailOfferCreator(policies, eligibility, agent);

        boolean stored = creator.proposeIfEligible("C-1001", claimId, "CAR-2024-0042", IncidentType.HAIL);

        assertThat(stored).isTrue();
        assertThat(agent.facts).hasSize(1);
        assertThat(agent.facts.getFirst().yearsAsCustomer()).isEqualTo(12);
    }

    @Test
    void ac1_activeTransactionFailsWithAClearErrorAndSkipsTheAgent() {
        RecordingAgent agent = new RecordingAgent();
        UUID claimId = UUID.randomUUID();
        HailOfferCreator creator = new HailOfferCreator(
                new Policies(OptionalInt.of(3), OptionalInt.of(5)), eligibility, agent);

        assertThatThrownBy(() -> QuarkusTransaction.requiringNew()
                .run(() -> creator.proposeIfEligible(CUSTOMER, claimId, POLICY, IncidentType.HAIL)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("proposeIfEligible must be called with no transaction open");
        assertThat(agent.facts).isEmpty();
        assertThat(offersOf(claimId)).isEmpty();
    }

    private boolean propose(Policies policies, RecordingAgent agent, UUID claimId) {
        HailOfferCreator creator = new HailOfferCreator(policies, eligibility, agent);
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

    private static final class RecordingAgent implements OfferAgent {

        private final List<OfferFacts> facts = new ArrayList<>();

        @Override
        public HailOffer write(String auditSubject, OfferFacts offerFacts) {
            facts.add(offerFacts);
            return new HailOffer("Add hail protection.", "Hail claim approved on a car policy without the option.");
        }
    }
}
