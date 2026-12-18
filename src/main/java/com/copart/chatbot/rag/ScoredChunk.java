package com.copart.chatbot.rag;

/** A chunk returned by vector search, with its embedding and cosine-similarity score to the query. */
public record ScoredChunk(DocumentChunk chunk, float[] vector, double score) {

    public String source() {
        return chunk.source();
    }

    public String text() {
        return chunk.text();
    }
}
