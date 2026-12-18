package com.copart.chatbot.rag;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Step 4: vector storage. A simple in-memory store with brute-force cosine search.
 * The knowledge base is ~40 chunks, so this is instant; pgvector/Chroma would be the production choice.
 */
@Component
public class InMemoryVectorStore {

    private record Entry(DocumentChunk chunk, float[] vector) {
    }

    private final List<Entry> entries = new CopyOnWriteArrayList<>();

    public void addAll(List<DocumentChunk> chunks, List<float[]> vectors) {
        if (chunks.size() != vectors.size()) {
            throw new IllegalArgumentException("chunks and vectors must be the same size");
        }
        for (int i = 0; i < chunks.size(); i++) {
            entries.add(new Entry(chunks.get(i), vectors.get(i)));
        }
    }

    /** Returns the topK most similar chunks, best first. */
    public List<ScoredChunk> search(float[] query, int topK) {
        return entries.stream()
                .map(e -> new ScoredChunk(e.chunk(), e.vector(), cosine(query, e.vector())))
                .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
                .limit(topK)
                .toList();
    }

    public int size() {
        return entries.size();
    }

    public List<DocumentChunk> allChunks() {
        return entries.stream().map(Entry::chunk).toList();
    }

    public void clear() {
        entries.clear();
    }

    public static double cosine(float[] a, float[] b) {
        if (a.length != b.length) {
            throw new IllegalArgumentException("Vector dimensions differ: " + a.length + " vs " + b.length);
        }
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return (na == 0 || nb == 0) ? 0 : dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
