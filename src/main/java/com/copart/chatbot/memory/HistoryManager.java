package com.copart.chatbot.memory;

import com.copart.chatbot.config.AiProperties;
import com.copart.chatbot.llm.ChatMessage;
import com.copart.chatbot.token.TokenCounter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Decides which part of the conversation is sent to the LLM.
 *
 * Optimized mode:
 *  1. Recent window: the last N user/assistant exchanges (ai.history-window) are sent verbatim.
 *  2. Older messages are replaced by a short extractive summary: the topics of the earlier user questions.
 *     (No extra LLM call, so it costs nothing and is deterministic. Trade-off: earlier answers are not kept.)
 *  3. Hard cap: if summary + window exceed ai.max-history-tokens, the oldest messages are dropped.
 *
 * Baseline mode sends the full history (used only for the optimization experiment).
 */
@Component
public class HistoryManager {

    static final String SUMMARY_PREFIX = "Earlier in this conversation the user asked about: ";
    private static final int MAX_SUMMARY_QUESTIONS = 10;
    private static final int MAX_WORDS_PER_QUESTION = 15;

    public record HistoryResult(String summary, List<ChatMessage> messages, int messagesOmitted) {
    }

    private final AiProperties ai;
    private final TokenCounter tokens;

    public HistoryManager(AiProperties ai, TokenCounter tokens) {
        this.ai = ai;
        this.tokens = tokens;
    }

    public HistoryResult build(List<ConversationMessage> past, boolean baseline) {
        List<ChatMessage> all = past.stream().map(m -> new ChatMessage(m.role(), m.content())).toList();
        if (baseline) {
            return new HistoryResult(null, all, 0);
        }

        int keep = ai.historyWindow() * 2;
        int split = Math.max(0, all.size() - keep);
        List<ChatMessage> older = all.subList(0, split);
        List<ChatMessage> recent = new ArrayList<>(all.subList(split, all.size()));
        String summary = summarize(older);
        int omitted = older.size();

        // Enforce the history token budget: drop oldest messages first, then the summary.
        while (!recent.isEmpty() && tokens.count(summary) + tokens.count(recent) > ai.maxHistoryTokens()) {
            recent.remove(0);
            omitted++;
        }
        // History must start with a user turn
        while (!recent.isEmpty() && !"user".equals(recent.get(0).role())) {
            recent.remove(0);
            omitted++;
        }
        if (summary != null && tokens.count(summary) + tokens.count(recent) > ai.maxHistoryTokens()) {
            summary = null;
        }
        return new HistoryResult(summary, recent, omitted);
    }

    static String summarize(List<ChatMessage> older) {
        List<String> questions = older.stream()
                .filter(m -> "user".equals(m.role()))
                .map(m -> firstWords(m.content()))
                .toList();
        if (questions.isEmpty()) {
            return null;
        }
        List<String> last = questions.subList(Math.max(0, questions.size() - MAX_SUMMARY_QUESTIONS), questions.size());
        return SUMMARY_PREFIX + String.join("; ", last);
    }

    private static String firstWords(String text) {
        String[] words = text.strip().split("\\s+");
        return words.length <= MAX_WORDS_PER_QUESTION
                ? String.join(" ", words)
                : String.join(" ", Arrays.copyOf(words, MAX_WORDS_PER_QUESTION)) + "...";
    }
}
