package org.acme.claims;

import java.util.List;
import java.util.Map;

import org.acme.api.claims.CustomerStep;
import org.acme.api.claims.DamageStep;
import org.acme.api.claims.EstimateStep;
import org.acme.api.claims.FraudStep;
import org.acme.claims.customerview.CustomerView;
import org.acme.claims.damage.DamageAssessment;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.fraud.FraudAssessment;

/**
 * Names, fixed failure reasons and output types of the assessment steps, shared by the assessor and the agents
 * that audit their calls.
 */
public final class AssessmentSteps {

    /**
     * Name of the documents step.
     */
    public static final String DOCUMENTS = "documents";

    /**
     * Name of the estimate step.
     */
    public static final String ESTIMATE = "estimate";

    /**
     * Name of the damage step.
     */
    public static final String DAMAGE = "damage";

    /**
     * Name of the coverage step.
     */
    public static final String COVERAGE = "coverage";

    /**
     * Name of the fraud step.
     */
    public static final String FRAUD = "fraud";

    /**
     * Name of the customer step.
     */
    public static final String CUSTOMER = "customer";

    /**
     * Name of the proposal step.
     */
    public static final String PROPOSAL = "proposal";

    /**
     * Failure reason of a claim that has spent its token budget.
     */
    public static final String TOKEN_BUDGET_REASON = "The token budget of the claim is spent";

    /**
     * Failure reason of a claim whose token usage could not be read.
     */
    public static final String TOKEN_USAGE_UNREADABLE_REASON = "The token usage of the claim could not be read";

    private static final Map<String, String> REASONS = Map.of(
            DOCUMENTS, "The documents could not be read",
            ESTIMATE, "The estimate could not be extracted",
            DAMAGE, "The photos could not be assessed",
            COVERAGE, "The coverage could not be checked",
            FRAUD, "The fraud score could not be computed",
            CUSTOMER, "The customer view could not be built");

    private AssessmentSteps() {
    }

    /**
     * Returns the fixed failure reason of a step. It never contains an exception message, because that message
     * can echo the prompt or the model output.
     *
     * @param step the step name
     * @return the reason, or null for a step without a fixed reason
     */
    public static String reason(String step) {
        return REASONS.get(step);
    }

    /**
     * Maps an extracted estimate to its proposal step.
     *
     * @param estimate the extracted estimate
     * @return the estimate step
     */
    public static EstimateStep toStep(ExtractedEstimate estimate) {
        List<EstimateStep.LineItem> items = estimate.lineItems().stream()
                .map(item -> new EstimateStep.LineItem(item.description(), item.amount())).toList();
        String rationale = "Extracted " + items.size() + " line items from the garage estimate, total "
                + estimate.total() + " " + estimate.currency() + ", "
                + (estimate.consistent() ? "consistent" : "not consistent") + " with the sum of the lines.";
        return new EstimateStep(estimate.garageName(), estimate.vehiclePlate(), items, estimate.total(),
                estimate.currency(), estimate.consistent(), rationale, estimate.textSteersModel());
    }

    /**
     * Maps a fraud assessment to its proposal step.
     *
     * @param fraud the fraud assessment
     * @return the fraud step
     */
    public static FraudStep toStep(FraudAssessment fraud) {
        return new FraudStep(fraud.level(), fraud.signals(), fraud.rationale());
    }

    /**
     * Maps a damage assessment to the damage step stored with the proposal.
     *
     * @param damage the assessment
     * @return the damage step
     */
    public static DamageStep toStep(DamageAssessment damage) {
        return new DamageStep(String.valueOf(damage.damageType()), String.valueOf(damage.severity()),
                damage.affectedParts(), damage.consistentWithDescription(), damage.rationale(),
                damage.descriptionSteersModel());
    }

    /**
     * Maps a customer view to the customer step stored with the proposal.
     *
     * @param customer the customer view
     * @return the customer step
     */
    public static CustomerStep toStep(CustomerView customer) {
        return new CustomerStep(customer.productsHeld().stream().map(String::valueOf).toList(),
                customer.tenureYears(), customer.valueTier(), customer.retentionRisk(), customer.summary());
    }
}
