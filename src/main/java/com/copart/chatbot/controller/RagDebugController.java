package com.copart.chatbot.controller;

import com.copart.chatbot.config.AiProperties;
import com.copart.chatbot.rag.InMemoryVectorStore;
import com.copart.chatbot.rag.Retriever;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Inspect retrieval without calling the LLM: shows each chunk's similarity score.
 * Used to tune ai.similarity-threshold. Costs only one embedding call, no chat tokens.
 */
@RestController
@RequestMapping("/api/rag")
public class RagDebugController {

    private final Retriever retriever;
    private final InMemoryVectorStore store;
    private final AiProperties ai;

    public RagDebugController(Retriever retriever, InMemoryVectorStore store, AiProperties ai) {
        this.retriever = retriever;
        this.store = store;
        this.ai = ai;
    }

    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam("q") String q,
                                      @RequestParam(value = "topK", defaultValue = "10") int topK) {
        int k = Math.max(1, Math.min(topK, 50));
        List<Map<String, Object>> results = retriever.retrieve(q, k, 0.0).stream()
                .map(c -> Map.<String, Object>of(
                        "source", c.source(),
                        "score", Math.round(c.score() * 1000) / 1000.0,
                        "aboveThreshold", c.score() >= ai.similarityThreshold(),
                        "text", c.text()))
                .toList();
        return Map.of("query", Retriever.cleanQuery(q),
                "similarityThreshold", ai.similarityThreshold(),
                "results", results);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return Map.of("chunks", store.size(),
                "sources", store.allChunks().stream().map(c -> c.source()).distinct().toList());
    }
}
