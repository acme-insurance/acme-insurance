package org.acme.claims.fraud;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.guardrail.OutputGuardrails;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that asks the chat model how suspicious a claim looks. It only receives the derived facts of a
 * {@link FraudCase}. {@link FraudAnswerGuardrail} checks the answer and reprompts once. Call it through {@link FraudScorer}, which adds the timeout and the error handling.
 */
@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface FraudAgent {

    /**
     * Assesses a claim from derived facts only.
     *
     * @param fraudCase the derived facts of the claim
     * @return the level, the signals and the rationale
     */
    @SystemMessage("""
            You score how suspicious an insurance claim looks, from derived facts only.
            "signals" lists the facts that raised suspicion (empty if none); "rationale" explains the level.
            """)
    @UserMessage("""
            Facts:
            - incidentType: {fraudCase.incidentType}
            - incidentDate: {fraudCase.incidentDate}
            - claimedAmount: {fraudCase.claimedAmount}
            - daysSinceLastCoverChange: {fraudCase.daysSinceLastCoverChange}
            - damageConsistentWithDescription: {fraudCase.damageConsistentWithDescription}
            - estimateConsistent: {fraudCase.estimateConsistent}
            - previousClaimsCount: {fraudCase.previousClaimsCount}
            - suspiciousClaimsAtGarageCount: {fraudCase.suspiciousClaimsAtGarageCount}
            - descriptionSteersModel: {fraudCase.descriptionSteersModel}
            """)
    @Timeout
    @OutputGuardrails(FraudAnswerGuardrail.class)
    FraudAssessment assess(FraudCase fraudCase);
}
