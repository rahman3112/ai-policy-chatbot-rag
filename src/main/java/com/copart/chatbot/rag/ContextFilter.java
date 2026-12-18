package com.copart.chatbot.rag;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Step 6: remove duplicate / highly overlapping chunks and cap how many go to the LLM.
 * Chunks arrive best-first, so when two overlap we keep the higher-scoring one.
 * Example: Travel_Policy and Expense_Policy both state the 10-day submission rule; only one is sent.
 */
@Component
public class ContextFilter {

    public record Result(List<ScoredChunk> kept, int duplicatesRemoved) {
    }

    public Result filter(List<ScoredChunk> ranked, int maxChunks, double dedupThreshold) {
        List<ScoredChunk> kept = new ArrayList<>();
        int duplicates = 0;
        for (ScoredChunk candidate : ranked) {
            if (kept.size() >= maxChunks) {
                break;
            }
            boolean duplicate = kept.stream().anyMatch(k ->
                    k.text().equalsIgnoreCase(candidate.text())
                            || InMemoryVectorStore.cosine(k.vector(), candidate.vector()) >= dedupThreshold);
            if (duplicate) {
                duplicates++;
            } else {
                kept.add(candidate);
            }
        }
        return new Result(kept, duplicates);
    }
}
