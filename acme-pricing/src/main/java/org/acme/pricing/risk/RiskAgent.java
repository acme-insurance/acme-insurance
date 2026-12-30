package org.acme.pricing.risk;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.acme.agentcall.AuditSubject;
import org.acme.agentcall.AuditedAgentCall;
import org.acme.guardrail.ValidatedAnswerGuardrail;
import dev.langchain4j.service.guardrail.OutputGuardrails;
import io.quarkiverse.langchain4j.RegisterAiService;
import org.acme.llm.AgentChatModelSupplier;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that rates the risk of a policy after a loss. It only receives {@link RiskFacts}: typed facts, no free
 * text and no identifier. It keeps no chat memory. The call is recorded in the audit log and every failure is
 * raised as an {@code AgentCallException} (ADR 0014). A blank rationale or a missing level asks the model again once.
 */
@ApplicationScoped
@RegisterAiService(chatLanguageModelSupplier = AgentChatModelSupplier.class,
        chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface RiskAgent {

    /**
     * Rates the risk of a policy.
     *
     * @param claimId the audit subject: the claim id. It never goes into the prompt.
     * @param facts the typed facts of the loss, the region and the policy
     * @return the risk level and its rationale
     */
    @SystemMessage("""
            You rate the risk of an insurance policy after a loss, from facts only.
            "level" is LOW, MEDIUM or HIGH. "rationale" explains the level in one or two sentences.
            """)
    @UserMessage("""
            Facts:
            - incidentType: {facts.incidentType}
            - region: {facts.region}
            - lossesInRegion: {facts.regionLosses}
            - totalOfLossesInRegionEur: {facts.regionTotal}
            - lossesOnPolicy: {facts.policyLosses}
            """)
    @AuditedAgentCall
    @OutputGuardrails(ValidatedAnswerGuardrail.class)
    @Timeout
    RiskAssessment assess(@AuditSubject String claimId, RiskFacts facts);
}
