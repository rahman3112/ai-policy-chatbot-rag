package com.copart.chatbot.service;

import com.copart.chatbot.llm.ChatMessage;
import com.copart.chatbot.rag.ScoredChunk;
import com.copart.chatbot.token.TokenCounter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Enforces ai.max-input-tokens. If the full prompt is too big it is reduced in this order:
 *   1. oldest history messages  (least valuable for the current question)
 *   2. the conversation summary
 *   3. lowest-ranked context chunks (always keeps at least the best chunk)
 * The question itself is already bounded by request validation (max 1000 chars).
 */
@Component
public class PromptBudgeter {

    public record BudgetedPrompt(List<ChatMessage> messages, List<ScoredChunk> chunks, String summary,
                                 List<ChatMessage> history, int historyMessagesTrimmed, int chunksTrimmed,
                                 boolean summaryDropped, int estimatedInputTokens) {
    }

    private final PromptBuilder promptBuilder;
    private final TokenCounter tokens;

    public PromptBudgeter(PromptBuilder promptBuilder, TokenCounter tokens) {
        this.promptBuilder = promptBuilder;
        this.tokens = tokens;
    }

    public BudgetedPrompt fit(String question, List<ScoredChunk> chunks, String summary,
                              List<ChatMessage> history, int maxInputTokens) {
        List<ScoredChunk> c = new ArrayList<>(chunks);
        List<ChatMessage> h = new ArrayList<>(history);
        String s = summary;
        int historyTrimmed = 0;
        int chunksTrimmed = 0;
        boolean summaryDropped = false;

        while (true) {
            List<ChatMessage> messages = promptBuilder.build(question, c, s, h);
            int estimate = tokens.count(messages);
            boolean canReduce = !h.isEmpty() || s != null || c.size() > 1;
            if (estimate <= maxInputTokens || !canReduce) {
                return new BudgetedPrompt(messages, c, s, h, historyTrimmed, chunksTrimmed, summaryDropped, estimate);
            }
            if (!h.isEmpty()) {
                h.remove(0);
                historyTrimmed++;
                // keep history starting with a user turn
                while (!h.isEmpty() && !"user".equals(h.get(0).role())) {
                    h.remove(0);
                    historyTrimmed++;
                }
            } else if (s != null) {
                s = null;
                summaryDropped = true;
            } else {
                c.remove(c.size() - 1);
                chunksTrimmed++;
            }
        }
    }
}
