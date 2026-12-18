package com.copart.chatbot.rag;

import com.copart.chatbot.llm.EmbeddingClient;
import org.springframework.stereotype.Component;

import java.util.List;

/** Steps 5: query cleanup -> embed the question -> vector search -> drop results below the threshold. */
@Component
public class Retriever {

    private final EmbeddingClient embeddings;
    private final InMemoryVectorStore store;

    public Retriever(EmbeddingClient embeddings, InMemoryVectorStore store) {
        this.embeddings = embeddings;
        this.store = store;
    }

    public List<ScoredChunk> retrieve(String question, int topK, double similarityThreshold) {
        String query = cleanQuery(question);
        if (query.isEmpty()) {
            return List.of();
        }
        float[] queryVector = embeddings.embed(List.of(query)).get(0);
        return store.search(queryVector, topK).stream()
                .filter(c -> c.score() >= similarityThreshold)
                .toList();
    }

    /** Normalises whitespace and strips control characters so noisy input doesn't waste tokens. */
    public static String cleanQuery(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("\\p{Cntrl}", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
