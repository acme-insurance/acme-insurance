package org.acme.claims.customerview;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import io.quarkiverse.langchain4j.RegisterAiService;

/**
 * AI Service that assesses what a customer is worth to an insurer. It only receives derived, non-medical facts. The
 * model call timeout comes from {@code acme.llm.timeout}.
 */
@RegisterAiService
public interface CustomerViewAiService {

    /**
     * Assesses a customer.
     *
     * @param facts the derived facts: tenure, number of policies, product type and status of each policy
     * @return the assessment
     */
    @SystemMessage("""
            You assess what a customer is worth to an insurer, so that a claims adjuster sees what a denial might cost.
            Answer with the value tier, the retention risk and a short summary.
            """)
    @UserMessage("Customer facts:\n{facts}")
    CustomerAssessment assess(String facts);
}
