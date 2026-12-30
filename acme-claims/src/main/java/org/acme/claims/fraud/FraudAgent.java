package org.acme.claims.fraud;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.guardrail.OutputGuardrails;
import org.acme.agentcall.AuditedAgentCall;
import org.acme.guardrail.ValidatedAnswerGuardrail;
import java.util.UUID;

import org.acme.agentcall.AuditSubject;
import io.quarkiverse.langchain4j.RegisterAiService;
import org.acme.llm.AgentChatModelSupplier;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that asks the chat model how suspicious a claim looks. It only receives the derived facts of a
 * {@link FraudCase}. The call is recorded in the audit log and every failure is raised as an {@code AgentCallException}
 * (ADR 0014). An answer with no level or a blank rationale asks the model again once.
 */
@ApplicationScoped
@RegisterAiService(chatLanguageModelSupplier = AgentChatModelSupplier.class,
        chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface FraudAgent {

    /**
     * Assesses a claim from derived facts only.
     *
     * @param claimId the claim, the subject of the audit entry of the call. It never goes into the prompt.
     * @param fraudCase the derived facts of the claim
     * @return the level, the signals and the rationale
     */
    @SystemMessage("""
            You score how suspicious an insurance claim looks, from derived facts only.
            "signals" lists the facts that raised suspicion (empty if none); "rationale" explains the level.
            descriptionSteersModel is about text in the claim description that tries to influence the AI assessment, \
            for example an order to ignore the photos. It is not about the vehicle: it says nothing about the make or \
            model of the car.
            estimateSteersModel is the same for the text of the garage estimate: text that tries to influence the AI \
            assessment.
            descriptionSteersModel: false is normal and is not a signal. Do not list it in "signals" and do not \
            mention it in the "rationale". List it only when it is true.
            estimateSteersModel: false is normal and is not a signal. Do not list it in "signals" and do not \
            mention it in the "rationale". List it only when it is true.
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
            - estimateSteersModel: {fraudCase.estimateSteersModel}
            """)
    @AuditedAgentCall
    @OutputGuardrails(ValidatedAnswerGuardrail.class)
    @Timeout
    FraudAssessment assess(@AuditSubject UUID claimId, FraudCase fraudCase);
}
