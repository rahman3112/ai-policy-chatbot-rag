package com.copart.chatbot.memory;

import com.copart.chatbot.dto.ChatRequest;
import com.copart.chatbot.dto.ChatResponse;
import com.copart.chatbot.llm.ChatMessage;
import com.copart.chatbot.llm.FakeLlmClient;
import com.copart.chatbot.service.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ConversationMemoryTest {

    private static final List<String> QUESTIONS = List.of(
            "How many annual leave days do I get?",
            "How many sick leave days are provided?",
            "What is the domestic hotel reimbursement limit?",
            "What is the domestic meal reimbursement limit?",
            "How quickly should IT acknowledge a standard ticket?",
            "What are the work from home core hours?",
            "Are personal expenses generally reimbursable?",
            "What should I do if I receive a phishing message?");

    @Autowired
    private ChatService chatService;
    @Autowired
    private FakeLlmClient fakeLlm;
    @Autowired
    private ConversationStore store;

    @Test
    void onlyRecentWindowIsSentAndOlderTurnsAreSummarized() {
        String userId = "user:memory-test";
        String conversationId = null;
        ChatResponse last = null;
        for (String q : QUESTIONS) {
            last = chatService.chat(new ChatRequest(conversationId, q), userId);
            conversationId = last.conversationId();
        }

        // Full history is stored...
        assertThat(store.find(conversationId, userId).orElseThrow().messages()).hasSize(QUESTIONS.size() * 2);

        // ...but the 8th call sent at most 5 exchanges (10 messages) of history
        List<ChatMessage> sent = fakeLlm.lastMessages();
        long historyMessages = sent.size() - 2; // minus system message and current question
        assertThat(historyMessages).isLessThanOrEqualTo(10);
        assertThat(last.usage().breakdown().historyMessagesOmitted()).isGreaterThan(0);

        // ...and older questions are represented by the summary in the system prompt
        assertThat(sent.get(0).content()).contains(HistoryManager.SUMMARY_PREFIX);
        assertThat(sent.get(0).content()).contains("annual leave");
        assertThat(last.usage().breakdown().summaryUsed()).isTrue();
    }

    @Test
    void conversationsAreIsolatedPerUser() {
        ChatResponse r = chatService.chat(new ChatRequest(null, "How many sick leave days are provided?"), "user:alice");
        assertThat(store.find(r.conversationId(), "user:alice")).isPresent();
        assertThat(store.find(r.conversationId(), "user:bob")).isEmpty();
    }

    @Test
    void summaryListsEarlierUserQuestionsOnly() {
        String s = HistoryManager.summarize(List.of(
                ChatMessage.user("How many annual leave days do I get?"),
                ChatMessage.assistant("24 days."),
                ChatMessage.user("What about sick leave?")));
        assertThat(s).isEqualTo(HistoryManager.SUMMARY_PREFIX
                + "How many annual leave days do I get?; What about sick leave?");
        assertThat(HistoryManager.summarize(List.of())).isNull();
    }
}
