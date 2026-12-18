package com.copart.chatbot.cost;

import com.copart.chatbot.dto.Usage;
import com.copart.chatbot.llm.FakeLlmClient;
import com.copart.chatbot.usage.UsageTracker;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Daily budget: default test limits are 10,000 tokens and 0.10 cost per user per day. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BudgetTest {

    private static final String QUESTION = "{\"message\":\"How many annual leave days do I get?\"}";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UsageTracker tracker;
    @Autowired
    private FakeLlmClient fakeLlm;

    @Test
    void tokenBudgetReachedBlocksTheLlmCallAndRecordsIt() throws Exception {
        tracker.recordRequest("user:token-budget-user", Usage.of(9000, 1000, 0.001)); // 10,000 tokens used
        int callsBefore = fakeLlm.callCount();

        mockMvc.perform(post("/api/chat").header("X-User-Id", "token-budget-user")
                        .contentType(MediaType.APPLICATION_JSON).content(QUESTION))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("DAILY_BUDGET_EXCEEDED"))
                .andExpect(jsonPath("$.limitType").value("TOKENS"))
                .andExpect(jsonPath("$.message").isNotEmpty());

        assertThat(fakeLlm.callCount()).isEqualTo(callsBefore);
        assertThat(tracker.today("user:token-budget-user").snapshot().blockedRequests()).isEqualTo(1);
        assertThat(tracker.recentBlocked())
                .anyMatch(e -> e.userId().equals("user:token-budget-user") && e.reason().equals("DAILY_BUDGET_TOKENS"));
    }

    @Test
    void costBudgetReachedBlocksTheLlmCall() throws Exception {
        tracker.recordRequest("user:cost-budget-user", Usage.of(100, 10, 0.10)); // cost limit reached
        int callsBefore = fakeLlm.callCount();

        mockMvc.perform(post("/api/chat").header("X-User-Id", "cost-budget-user")
                        .contentType(MediaType.APPLICATION_JSON).content(QUESTION))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.limitType").value("COST"));

        assertThat(fakeLlm.callCount()).isEqualTo(callsBefore);
    }

    @Test
    void userUnderBudgetIsServed() throws Exception {
        mockMvc.perform(post("/api/chat").header("X-User-Id", "fresh-user")
                        .contentType(MediaType.APPLICATION_JSON).content(QUESTION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usage.totalTokens").isNumber());
    }
}
