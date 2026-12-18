package com.copart.chatbot.llm;

import com.copart.chatbot.service.PromptBuilder;
import com.copart.chatbot.token.TokenCounter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline LLM stand-in. "Answers" by echoing the highest-ranked context excerpt, so tests are
 * deterministic and free. Counts calls so tests can assert the real LLM would NOT have been called.
 */
@Component
@ConditionalOnProperty(name = "ai.provider", havingValue = "fake")
public class FakeLlmClient implements LlmClient {

    private static final Pattern FIRST_EXCERPT =
            Pattern.compile("\\[1] \\(source: ([^)]+)\\)\\R(.+)");

    private final TokenCounter tokenCounter;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile List<ChatMessage> lastMessages = List.of();

    public FakeLlmClient(TokenCounter tokenCounter) {
        this.tokenCounter = tokenCounter;
    }

    @Override
    public LlmResponse chat(List<ChatMessage> messages, int maxOutputTokens, String reasoningEffort) {
        calls.incrementAndGet();
        lastMessages = List.copyOf(messages);
        String answer = PromptBuilder.NOT_FOUND;
        for (ChatMessage m : messages) {
            Matcher matcher = FIRST_EXCERPT.matcher(m.content());
            if (matcher.find()) {
                answer = matcher.group(2).trim() + "\nSOURCES: " + matcher.group(1).trim();
                break;
            }
        }
        return new LlmResponse(answer, tokenCounter.count(messages), tokenCounter.count(answer));
    }

    public int callCount() {
        return calls.get();
    }

    /** The exact messages sent on the most recent call (lets tests inspect history/context trimming). */
    public List<ChatMessage> lastMessages() {
        return lastMessages;
    }
}
