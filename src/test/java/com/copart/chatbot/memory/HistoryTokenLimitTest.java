package com.copart.chatbot.memory;

import com.copart.chatbot.token.TokenCounter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "ai.max-history-tokens=60")
@ActiveProfiles("test")
class HistoryTokenLimitTest {

    @Autowired
    private HistoryManager historyManager;
    @Autowired
    private TokenCounter tokens;

    @Test
    void historyIsTrimmedToMaxHistoryTokens() {
        List<ConversationMessage> past = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            past.add(new ConversationMessage("user", "Question number " + i + " about the leave policy and benefits?", Instant.now()));
            past.add(new ConversationMessage("assistant", "A fairly long answer number " + i
                    + " that repeats policy details to use up plenty of tokens in the history.", Instant.now()));
        }

        HistoryManager.HistoryResult result = historyManager.build(past, false);

        int used = tokens.count(result.messages()) + tokens.count(result.summary());
        assertThat(used).isLessThanOrEqualTo(60);
        assertThat(result.messagesOmitted()).isGreaterThan(0);
        if (!result.messages().isEmpty()) {
            assertThat(result.messages().get(0).role()).isEqualTo("user");
        }
    }

    @Test
    void baselineModeSendsFullHistory() {
        List<ConversationMessage> past = List.of(
                new ConversationMessage("user", "q1", Instant.now()),
                new ConversationMessage("assistant", "a1", Instant.now()));
        assertThat(historyManager.build(past, true).messages()).hasSize(2);
    }
}
