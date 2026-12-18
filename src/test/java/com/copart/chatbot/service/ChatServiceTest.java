package com.copart.chatbot.service;

import com.copart.chatbot.dto.ChatRequest;
import com.copart.chatbot.dto.ChatResponse;
import com.copart.chatbot.llm.FakeLlmClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ChatServiceTest {

    @Autowired
    private ChatService chatService;
    @Autowired
    private FakeLlmClient fakeLlm;

    @Test
    void knownAnswerIsGroundedWithSourceAndUsage() {
        ChatResponse r = chatService.chat(new ChatRequest(null, "How many annual leave days do I get?"), "user:test");

        assertThat(r.answer()).contains("24");
        assertThat(r.sources()).containsExactly("Leave_Policy.txt");
        assertThat(r.conversationId()).isNotBlank();
        assertThat(r.usage().inputTokens()).isPositive();
        assertThat(r.usage().totalTokens())
                .isEqualTo(r.usage().inputTokens() + r.usage().outputTokens());
        assertThat(r.usage().breakdown().llmCalled()).isTrue();
        assertThat(r.usage().breakdown().chunksSentToLlm()).isLessThanOrEqualTo(5);
    }

    @Test
    void unsupportedQuestionReturnsNotFoundWithoutCallingTheLlm() {
        int callsBefore = fakeLlm.callCount();

        ChatResponse r = chatService.chat(new ChatRequest(null, "What is the CEO's salary?"), "user:test");

        assertThat(r.answer()).isEqualTo(PromptBuilder.NOT_FOUND);
        assertThat(r.sources()).isEmpty();
        assertThat(r.usage().totalTokens()).isZero();
        assertThat(r.usage().breakdown().llmCalled()).isFalse();
        assertThat(fakeLlm.callCount()).isEqualTo(callsBefore);
    }
}
