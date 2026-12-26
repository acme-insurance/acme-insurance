package org.acme.tokenusage;

import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Passes the token usage and the model names of every chat model response to the {@link TokenUsageScope} open on the thread.
 */
@ApplicationScoped
public class TokenUsageListener implements ChatModelListener {

    @Override
    public void onResponse(ChatModelResponseContext context) {
        TokenUsageScope.report(context.chatResponse().tokenUsage());
        TokenUsageScope.reportModels(context.chatRequest().modelName(), context.chatResponse().modelName());
    }
}
