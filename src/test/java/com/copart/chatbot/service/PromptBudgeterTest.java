package com.copart.chatbot.service;

import com.copart.chatbot.llm.ChatMessage;
import com.copart.chatbot.rag.DocumentChunk;
import com.copart.chatbot.rag.ScoredChunk;
import com.copart.chatbot.token.TokenCounter;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Token-limit test: the prompt must never exceed max-input-tokens. */
class PromptBudgeterTest {

    private final TokenCounter tokens = new TokenCounter();
    private final PromptBudgeter budgeter = new PromptBudgeter(new PromptBuilder(), tokens);

    private static List<ScoredChunk> chunks(int n) {
        List<ScoredChunk> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String text = "Policy chunk " + i + " with a reasonable amount of policy wording to consume tokens in the prompt.";
            list.add(new ScoredChunk(new DocumentChunk("c" + i, "Doc" + i + ".txt", text, 20), new float[]{1f}, 1.0 - i * 0.1));
        }
        return list;
    }

    private static List<ChatMessage> history(int exchanges) {
        List<ChatMessage> h = new ArrayList<>();
        for (int i = 0; i < exchanges; i++) {
            h.add(ChatMessage.user("Earlier question " + i + " about some policy topic in quite a lot of detail?"));
            h.add(ChatMessage.assistant("Earlier answer " + i + " which is also fairly long and detailed for testing."));
        }
        return h;
    }

    @Test
    void underTheLimitNothingIsTrimmed() {
        PromptBudgeter.BudgetedPrompt p = budgeter.fit("Question?", chunks(3), null, history(1), 4000);
        assertThat(p.chunks()).hasSize(3);
        assertThat(p.history()).hasSize(2);
        assertThat(p.historyMessagesTrimmed()).isZero();
    }

    @Test
    void historyIsTrimmedBeforeContext() {
        int full = budgeter.fit("Question?", chunks(5), "summary of older turns", history(5), Integer.MAX_VALUE)
                .estimatedInputTokens();
        int limit = full - 60; // a little too big: removing some history is enough

        PromptBudgeter.BudgetedPrompt p = budgeter.fit("Question?", chunks(5), "summary of older turns", history(5), limit);

        assertThat(p.estimatedInputTokens()).isLessThanOrEqualTo(limit);
        assertThat(p.historyMessagesTrimmed()).isPositive();
        assertThat(p.chunks()).hasSize(5);
        assertThat(tokens.count(p.messages())).isEqualTo(p.estimatedInputTokens());
    }

    @Test
    void whenVeryTightContextIsTrimmedButBestChunkKept() {
        PromptBudgeter.BudgetedPrompt p = budgeter.fit("Question?", chunks(5), "summary", history(5), 200);

        assertThat(p.estimatedInputTokens()).isLessThanOrEqualTo(200);
        assertThat(p.history()).isEmpty();
        assertThat(p.summaryDropped()).isTrue();
        assertThat(p.chunksTrimmed()).isPositive();
        assertThat(p.chunks().get(0).chunk().id()).isEqualTo("c0"); // highest-ranked chunk survives
    }
}
