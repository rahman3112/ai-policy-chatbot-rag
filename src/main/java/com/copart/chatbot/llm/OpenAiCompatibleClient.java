package com.copart.chatbot.llm;

import com.copart.chatbot.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Calls any OpenAI-compatible API (/chat/completions and /embeddings).
 * Gemini exposes this at https://generativelanguage.googleapis.com/v1beta/openai, so switching to
 * OpenAI, Groq or a local Ollama only needs a different base-url / model / key in application.yml.
 */
@Component
@ConditionalOnProperty(name = "ai.provider", havingValue = "gemini", matchIfMissing = true)
public class OpenAiCompatibleClient implements LlmClient, EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleClient.class);
    private static final int EMBEDDING_BATCH_SIZE = 50;

    private final AiProperties ai;
    private final RestClient rest;

    public OpenAiCompatibleClient(AiProperties ai, RestClient.Builder builder) {
        if (!ai.isApiKeyConfigured()) {
            throw new IllegalStateException(
                    "No API key found. Set the GEMINI_API_KEY environment variable, or run with ai.provider=fake.");
        }
        this.ai = ai;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.rest = builder
                .baseUrl(stripTrailingSlash(ai.baseUrl()))
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + ai.apiKey())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
        log.info("LLM provider: OpenAI-compatible endpoint, chat model={}, embedding model={}",
                ai.chatModel(), ai.embeddingModel());
    }

    @Override
    public LlmResponse chat(List<ChatMessage> messages, int maxOutputTokens) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", ai.chatModel());
        body.put("messages", messages.stream()
                .map(m -> Map.of("role", m.role(), "content", m.content()))
                .toList());
        body.put("max_tokens", maxOutputTokens);
        if (ai.reasoningEffort() != null && !ai.reasoningEffort().isBlank()) {
            body.put("reasoning_effort", ai.reasoningEffort());
        }

        JsonNode res = post("/chat/completions", body);
        String content = res.path("choices").path(0).path("message").path("content").asText("");

        JsonNode usage = res.path("usage");
        int prompt = usage.path("prompt_tokens").asInt(-1);
        int completion = usage.path("completion_tokens").asInt(-1);
        int total = usage.path("total_tokens").asInt(-1);
        // Thinking models bill "thinking" tokens as output; total - prompt captures them when reported.
        int output = (total > 0 && prompt >= 0) ? Math.max(total - prompt, completion) : completion;
        return new LlmResponse(content.trim(), prompt, output);
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        List<float[]> result = new ArrayList<>(texts.size());
        for (int start = 0; start < texts.size(); start += EMBEDDING_BATCH_SIZE) {
            List<String> batch = texts.subList(start, Math.min(start + EMBEDDING_BATCH_SIZE, texts.size()));
            JsonNode res = post("/embeddings", Map.of("model", ai.embeddingModel(), "input", batch));

            float[][] vectors = new float[batch.size()][];
            int position = 0;
            for (JsonNode item : res.path("data")) {
                int index = item.has("index") ? item.get("index").asInt() : position;
                JsonNode values = item.path("embedding");
                float[] v = new float[values.size()];
                for (int i = 0; i < v.length; i++) {
                    v[i] = (float) values.get(i).asDouble();
                }
                vectors[index] = v;
                position++;
            }
            for (float[] v : vectors) {
                if (v == null) {
                    throw new LlmException("Embedding response was missing vectors");
                }
                result.add(v);
            }
        }
        return result;
    }

    private JsonNode post(String path, Object body) {
        try {
            JsonNode res = rest.post().uri(path).body(body).retrieve().body(JsonNode.class);
            if (res == null) {
                throw new LlmException("Empty response from " + path);
            }
            return res;
        } catch (RestClientResponseException e) {
            // Log status + provider message only; never the prompt or the key.
            throw new LlmException("Provider call " + path + " failed: HTTP " + e.getStatusCode().value()
                    + " " + abbreviate(e.getResponseBodyAsString()), e);
        } catch (RestClientException e) {
            throw new LlmException("Provider call " + path + " failed: " + e.getMessage(), e);
        }
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
