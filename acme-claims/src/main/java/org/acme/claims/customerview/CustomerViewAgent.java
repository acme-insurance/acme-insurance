package org.acme.claims.customerview;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import org.acme.agentcall.AuditSubject;
import dev.langchain4j.service.guardrail.OutputGuardrails;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that assesses what a customer is worth to an insurer. It only receives derived, non-medical facts. The
 * model call timeout comes from {@code acme.llm.timeout}. It keeps no chat memory, so each assessment stands alone,
 * and {@link CustomerAssessmentGuardrail} reprompts once when the answer is incomplete.
 */
@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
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
    @Timeout
    @OutputGuardrails(CustomerAssessmentGuardrail.class)
    CustomerAssessment assess(@AuditSubject String claimId, @V("facts") CustomerFacts facts);
}
