package org.acme.crm.offer;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.guardrail.OutputGuardrails;
import dev.langchain4j.service.UserMessage;
import io.quarkiverse.langchain4j.RegisterAiService;
import org.acme.llm.AgentChatModelSupplier;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.agentcall.AuditSubject;
import org.acme.agentcall.AuditedAgentCall;
import org.acme.agentcall.Priority;
import org.acme.guardrail.ValidatedAnswerGuardrail;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that writes a retention offer. It only receives {@link OfferFacts}: typed facts, no free text. It keeps
 * no chat memory. The call is recorded in the audit log
 * and every failure is raised as an {@link org.acme.agentcall.AgentCallException} (ADR 0014).
 */
@ApplicationScoped
@RegisterAiService(chatLanguageModelSupplier = AgentChatModelSupplier.class,
        chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface OfferAgent {

    /**
     * Writes an offer.
     *
     * @param claimId the audit subject: the claim of the offer. It never goes into the prompt.
     * @param facts the typed facts of the policy
     * @return the offer text and its rationale
     */
    @SystemMessage("""
            You write a short retention offer for an insurance customer whose claim was approved after a hail event.
            The offer is a free review of their insurance cover with an adviser before the renewal.
            Use only the facts given. Never promise or mention a discount, a credit, a gift, a price, an amount of money
            or a percentage: nobody has approved one.
            "text" is the offer the customer reads; "rationale" explains why it is made this way.
            """)
    @UserMessage("""
            Facts:
            - productType: {facts.productType}
            - yearsAsCustomer: {facts.yearsAsCustomer}
            - monthsBeforeRenewal: {facts.monthsBeforeRenewal}
            """)
    @AuditedAgentCall(priority = Priority.LOW)
    @OutputGuardrails(ValidatedAnswerGuardrail.class)
    @Timeout
    HailOffer write(@AuditSubject String claimId, OfferFacts facts);
}
