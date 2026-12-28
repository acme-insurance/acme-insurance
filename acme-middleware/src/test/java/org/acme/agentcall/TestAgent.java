package org.acme.agentcall;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.temporal.ChronoUnit;

import org.eclipse.microprofile.faulttolerance.Timeout;

/**
 * AI Service that only exists in the tests of the module.
 */
@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface TestAgent {

    @SystemMessage("You repeat the text.")
    @UserMessage("Text: {text}")
    @AuditedAgentCall
    @Timeout
    TestAnswer repeat(@AuditSubject String claimId, @V("text") String text);

    @SystemMessage("You repeat the text.")
    @UserMessage("Text: {text}")
    @AuditedAgentCall
    @Timeout
    TestAnswer repeatWithPhoto(@AuditSubject String claimId, @V("text") String text,
            @NotAudited @V("photo") String photo);

    @SystemMessage("You repeat the text.")
    @UserMessage("Text: {text}")
    @AuditedAgentCall
    @Timeout(value = 200, unit = ChronoUnit.MILLIS)
    TestAnswer repeatWithShortTimeout(@AuditSubject String claimId, @V("text") String text);
}
