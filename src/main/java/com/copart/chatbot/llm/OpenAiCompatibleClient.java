package com.copart.chatbot.llm;

import com.copart.chatbot.config.AiProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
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
    private static final int MAX_ATTEMPTS = 3;

    private final AiProperties ai;
    private final RestClient rest;
    private final ObjectMapper mapper;

    public OpenAiCompatibleClient(AiProperties ai, RestClient.Builder builder, ObjectMapper mapper) {
        if (!ai.isApiKeyConfigured()) {
            throw new IllegalStateException(
                    "No API key found. Set the GEMINI_API_KEY environment variable, or run with ai.provider=fake.");
        }
        this.ai = ai;
        this.mapper = mapper;
        // JDK HttpClient (HTTP/2 capable) instead of HttpURLConnection
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(45));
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
    public LlmResponse chat(List<ChatMessage> messages, int maxOutputTokens, String reasoningEffort) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", ai.chatModel());
        body.put("messages", messages.stream()
                .map(m -> Map.of("role", m.role(), "content", m.content()))
                .toList());
        body.put("max_tokens", maxOutputTokens);
        if (reasoningEffort != null && !reasoningEffort.isBlank()) {
            body.put("reasoning_effort", reasoningEffort);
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

    /**
     * POST with a small retry for transient provider problems (429, 5xx, empty or non-JSON body).
     * The body is read as text and parsed here, so an unexpected Content-Type can't break parsing.
     */
    private JsonNode post(String path, Object body) {
        LlmException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            long start = System.currentTimeMillis();
            try {
                String raw = rest.post().uri(path).body(body).retrieve().body(String.class);
                if (raw == null || raw.isBlank()) {
                    throw new LlmException("Empty response from " + path);
                }
                try {
                    return mapper.readTree(raw);
                } catch (JsonProcessingException e) {
                    throw new LlmException("Non-JSON response from " + path + ": " + abbreviate(raw));
                }
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                // Log status + provider message only; never the prompt or the key.
                last = new LlmException("Provider call " + path + " failed: HTTP " + status + " "
                        + abbreviate(e.getResponseBodyAsString()), e);
                if (status != 429 && status < 500) {
                    throw last; // 4xx other than rate limit: retrying won't help
                }
            } catch (LlmException e) {
                last = e;
            } catch (RestClientException e) {
                last = new LlmException("Provider call " + path + " failed: " + e.getMessage(), e);
            }
            log.warn("Attempt {}/{} for {} failed after {} ms: {}", attempt, MAX_ATTEMPTS, path,
                    System.currentTimeMillis() - start, last.getMessage());
            if (attempt < MAX_ATTEMPTS) {
                sleep(2000L * attempt);
            }
        }
        throw last;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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
