package com.copart.chatbot.llm;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Offline, deterministic "embedding": a hashed bag-of-words vector.
 * Good enough for keyword-style retrieval in tests, needs no network or API key.
 */
@Component
@ConditionalOnProperty(name = "ai.provider", havingValue = "fake")
public class FakeEmbeddingClient implements EmbeddingClient {

    private static final int DIMENSIONS = 512;
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "the", "is", "are", "am", "be", "to", "of", "in", "on", "for", "and", "or", "do", "does",
            "i", "me", "my", "we", "you", "it", "can", "how", "what", "who", "when", "many", "much", "should",
            "get", "per", "up", "may", "into", "from", "where", "with", "by", "at", "as", "that", "this", "not",
            "if", "any", "there", "which", "will", "would", "every", "each", "quickly", "soon");

    @Override
    public List<float[]> embed(List<String> texts) {
        return texts.stream().map(FakeEmbeddingClient::embedOne).toList();
    }

    static float[] embedOne(String text) {
        float[] v = new float[DIMENSIONS];
        for (String word : tokenize(text)) {
            v[Math.floorMod(word.hashCode(), DIMENSIONS)] += 1f;
        }
        double norm = 0;
        for (float x : v) {
            norm += x * x;
        }
        if (norm > 0) {
            float n = (float) Math.sqrt(norm);
            for (int i = 0; i < v.length; i++) {
                v[i] /= n;
            }
        }
        return v;
    }

    static List<String> tokenize(String text) {
        List<String> words = new ArrayList<>();
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (w.length() < 2 || STOP_WORDS.contains(w)) {
                continue;
            }
            if (w.length() > 3 && w.endsWith("s")) {
                w = w.substring(0, w.length() - 1); // naive plural stemming: days -> day
            }
            words.add(w);
        }
        return words;
    }
}
