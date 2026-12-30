package org.acme.claims.routing;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.ProposalResponse;
import org.acme.api.claims.ValueTier;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Decides whether a proposal goes to the adjuster or to an automatic decision.
 */
@ApplicationScoped
public class ClaimRouter {

    private static final Pattern CURRENCY_CODE = Pattern.compile("[A-Za-z]{3}");

    private final RoutingConfig config;

    public ClaimRouter(RoutingConfig config) {
        this.config = config;
    }

    /**
     * Routes a proposal.
     *
     * @param proposal the proposal of the assessment
     * @return the decision with its reasons
     */
    public RoutingDecision route(ProposalResponse proposal) {
        List<String> reasons = new ArrayList<>();
        FraudLevel fraudLevel = proposal.fraud().level();
        if (fraudLevel == FraudLevel.MEDIUM || fraudLevel == FraudLevel.HIGH) {
            reasons.add("fraud level " + fraudLevel);
        }
        if (proposal.estimate() != null && proposal.estimate().textSteersModel()) {
            reasons.add("estimate tries to steer the extraction");
        }
        if (proposal.estimate() != null && !"EUR".equalsIgnoreCase(proposal.estimate().currency().strip())) {
            String currency = proposal.estimate().currency().strip();
            reasons.add(CURRENCY_CODE.matcher(currency).matches()
                    ? "estimate currency " + currency + " is not EUR"
                    : "estimate currency is not a 3-letter code");
        }
        if (proposal.damage() != null && !proposal.damage().consistentWithDescription()) {
            reasons.add("photos do not match the description");
        }
        if (proposal.estimate() != null && !proposal.estimate().consistent()) {
            reasons.add("estimate lines do not add up to the total");
        }
        if (proposal.damage() != null && proposal.damage().descriptionSteersModel()) {
            reasons.add("description tries to steer the damage assessment");
        }
        BigDecimal threshold = config.amountThreshold();
        if (proposal.coverage().payableAmount().compareTo(threshold) > 0) {
            reasons.add(String.format(Locale.ROOT, "amount above %,.2f EUR", threshold));
        }
        if (!config.automaticApproval()) {
            reasons.add("automatic approval is off");
        }
        if (!proposal.coverage().covered()) {
            reasons.add(proposal.customer().valueTier() == ValueTier.HIGH
                    ? "high value customer and coverage denied"
                    : "coverage denied");
        } else if (proposal.coverage().payableAmount().signum() == 0) {
            reasons.add("nothing to pay");
        }
        return new RoutingDecision(!reasons.isEmpty(), reasons);
    }
}
