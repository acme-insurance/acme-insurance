package org.acme.agentcall;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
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
    TestAnswer repeat(@AuditSubject String claimId, String text);

    @SystemMessage("You repeat the text.")
    @UserMessage("Text: {text}")
    @AuditedAgentCall
    @Timeout
    TestAnswer repeatWithPhoto(@AuditSubject String claimId, String text,
            @NotAudited String photo);

    @SystemMessage("You repeat the text.")
    @UserMessage("Text: {text}")
    @AuditedAgentCall
    @Timeout(value = 200, unit = ChronoUnit.MILLIS)
    TestAnswer repeatWithShortTimeout(@AuditSubject String claimId, String text);

    @SystemMessage("You repeat the text.")
    @UserMessage("Text: {text}")
    @AuditedAgentCall
    @Timeout
    TestAnswer repeatWithNote(@AuditSubject String claimId, String text, String note);

    @SystemMessage("You repeat the text.")
    @UserMessage("Text: {text}")
    @AuditedAgentCall(priority = Priority.LOW)
    @Timeout
    TestAnswer repeatLowPriority(@AuditSubject String claimId, String text);
}
