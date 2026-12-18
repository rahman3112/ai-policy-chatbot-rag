package com.copart.chatbot.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContextFilterTest {

    private final ContextFilter filter = new ContextFilter();

    private static ScoredChunk chunk(String id, String text, float[] v, double score) {
        return new ScoredChunk(new DocumentChunk(id, id + ".txt", text, 10), v, score);
    }

    @Test
    void removesNearDuplicatesAndKeepsTheHigherScoringOne() {
        ScoredChunk a = chunk("A", "Submit within 10 days", new float[]{1f, 0f}, 0.9);
        ScoredChunk aDup = chunk("B", "Submit within ten days", new float[]{0.99f, 0.01f}, 0.8);
        ScoredChunk other = chunk("C", "Hotel limit", new float[]{0f, 1f}, 0.7);

        ContextFilter.Result result = filter.filter(List.of(a, aDup, other), 5, 0.95);

        assertThat(result.kept()).containsExactly(a, other);
        assertThat(result.duplicatesRemoved()).isEqualTo(1);
    }

    @Test
    void capsAtMaxChunks() {
        List<ScoredChunk> many = List.of(
                chunk("A", "a", new float[]{1, 0, 0}, 0.9),
                chunk("B", "b", new float[]{0, 1, 0}, 0.8),
                chunk("C", "c", new float[]{0, 0, 1}, 0.7));
        assertThat(filter.filter(many, 2, 0.95).kept()).hasSize(2);
    }
}
