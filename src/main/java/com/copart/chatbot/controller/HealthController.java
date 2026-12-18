package com.copart.chatbot.controller;

import com.copart.chatbot.config.AiProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Quick check that the app started and picked up its configuration. Never returns the key itself. */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final AiProperties ai;

    public HealthController(AiProperties ai) {
        this.ai = ai;
    }

    @GetMapping
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("provider", ai.provider());
        body.put("mode", ai.mode());
        body.put("chatModel", ai.chatModel());
        body.put("embeddingModel", ai.embeddingModel());
        body.put("apiKeyConfigured", ai.isApiKeyConfigured());
        return body;
    }
}
