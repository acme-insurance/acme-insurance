package org.acme.claims.customerview;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.acme.agentcall.AuditSubject;
import dev.langchain4j.service.guardrail.OutputGuardrails;
import org.acme.agentcall.AuditedAgentCall;
import org.acme.guardrail.ValidatedAnswerGuardrail;
import io.quarkiverse.langchain4j.RegisterAiService;
import org.acme.llm.AgentChatModelSupplier;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that assesses what a customer is worth to an insurer. It only receives derived, non-medical facts. The
 * model call timeout comes from {@code acme.llm.timeout}. It keeps no chat memory, so each assessment stands alone,
 * the call is recorded in the audit log and every failure is raised as an {@code AgentCallException} (ADR 0014). An
 * incomplete answer asks the model again once.
 */
@ApplicationScoped
@RegisterAiService(chatLanguageModelSupplier = AgentChatModelSupplier.class,
        chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface CustomerViewAgent {

    /**
     * Assesses a customer.
     *
     * @param claimId the id of the claim, the subject of the audit entry. It never goes into the prompt.
     * @param facts the derived facts of the customer
     * @return the assessment
     */
    @SystemMessage("""
            You assess what a customer is worth to an insurer, so that a claims adjuster sees what a denial might cost.
            Answer with the value tier, the retention risk and a short summary.
            """)
    @UserMessage("""
            Customer facts:
            Tenure: {facts.tenureYears} years
            Number of policies: {facts.policyCount}
            {#for policy in facts.policies}
            - {policy.productType}, {policy.status}
            {/for}
            """)
    @AuditedAgentCall
    @OutputGuardrails(ValidatedAnswerGuardrail.class)
    @Timeout
    CustomerAssessment assess(@AuditSubject String claimId, CustomerFacts facts);
}
