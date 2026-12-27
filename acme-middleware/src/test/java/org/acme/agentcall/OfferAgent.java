package org.acme.agentcall;

import dev.langchain4j.service.guardrail.OutputGuardrails;
import dev.langchain4j.service.UserMessage;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.guardrail.ValidatedAnswerGuardrail;
import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that only exists in the tests of the module.
 */
@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface OfferAgent {

    @UserMessage("Write an offer")
    @OutputGuardrails(ValidatedAnswerGuardrail.class)
    @Timeout
    Offer offer();
}
