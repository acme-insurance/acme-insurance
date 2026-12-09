package org.acme.claims.routing;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ProposalResponse;

/**
 * Decides whether a proposal goes to the adjuster or to an automatic decision.
 */
@ApplicationScoped
public class ClaimRouter {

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
        throw new UnsupportedOperationException();
    }
}
