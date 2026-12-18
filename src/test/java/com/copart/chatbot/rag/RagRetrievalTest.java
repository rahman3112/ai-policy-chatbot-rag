package com.copart.chatbot.rag;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class RagRetrievalTest {

    @Autowired
    private Retriever retriever;
    @Autowired
    private InMemoryVectorStore store;

    @Test
    void allSevenPolicyDocumentsAreIngestedWithoutBoilerplate() {
        assertThat(store.size()).isGreaterThan(20);
        assertThat(store.allChunks().stream().map(DocumentChunk::source).distinct()).hasSize(7);
        assertThat(store.allChunks()).noneMatch(c -> c.text().contains("fictional"));
    }

    @Test
    void annualLeaveQuestionRetrievesLeavePolicy() {
        assertTopSource("How many annual leave days do I get?", "Leave_Policy.txt");
    }

    @Test
    void hotelQuestionRetrievesTravelPolicy() {
        assertTopSource("What is the domestic hotel reimbursement limit?", "Travel_Policy.txt");
    }

    @Test
    void ticketQuestionRetrievesItPolicy() {
        assertTopSource("How quickly does IT acknowledge a standard ticket?", "IT_Support_Policy.txt");
    }

    @Test
    void workFromHomeQuestionRetrievesWfhPolicy() {
        assertTopSource("Can I work from home three days every week?", "Work_From_Home_Policy.txt");
    }

    @Test
    void unrelatedQuestionRetrievesNothingAboveThreshold() {
        assertThat(retriever.retrieve("What is the CEO's salary?", 5, 0.2)).isEmpty();
    }

    private void assertTopSource(String question, String expectedSource) {
        List<ScoredChunk> results = retriever.retrieve(question, 5, 0.2);
        assertThat(results).isNotEmpty();
        assertThat(results.get(0).source()).isEqualTo(expectedSource);
    }
}
