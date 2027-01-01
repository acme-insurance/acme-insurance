package org.acme.crm.offer;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.agentcall.AgentCallShedException;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Test double of the offer agent: each call is answered by a behaviour the test sets. By default it sheds. Enabled
 * only by the profile of {@link DeferredOfferTest}.
 */
@Alternative
@ApplicationScoped
public class ControlledOfferAgent implements OfferAgent {

    private final List<OfferFacts> calls = new CopyOnWriteArrayList<>();
    private volatile Function<OfferFacts, HailOffer> behaviour = ControlledOfferAgent::shed;

    @Override
    public HailOffer write(String claimId, OfferFacts facts) {
        calls.add(facts);
        return behaviour.apply(facts);
    }

    void reset(Function<OfferFacts, HailOffer> newBehaviour) {
        calls.clear();
        behaviour = newBehaviour;
    }

    List<OfferFacts> calls() {
        return List.copyOf(calls);
    }

    static HailOffer shed(OfferFacts facts) {
        throw new AgentCallShedException("shed");
    }
}
