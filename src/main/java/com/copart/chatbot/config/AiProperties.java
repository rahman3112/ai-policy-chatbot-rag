package com.copart.chatbot.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * All AI-related settings, bound from the "ai" section of application.yml.
 * Nothing here is hard-coded: models, limits and prices all come from configuration.
 */
@Validated
@ConfigurationProperties(prefix = "ai")
public record AiProperties(
        /* "gemini" = real LLM calls, "fake" = offline stub used by tests / no API key */
        @NotBlank String provider,
        /* "optimized" or "baseline" (used for the token-optimization experiment) */
        @NotBlank String mode,

        /* OpenAI-compatible endpoint (Gemini, OpenAI, Groq and Ollama all expose one) */
        @NotBlank String baseUrl,
        /* Read from the GEMINI_API_KEY environment variable, never committed */
        String apiKey,
        @NotBlank String chatModel,
        @NotBlank String embeddingModel,
        /* Optional: "none" / "minimal" / "low" ... keeps thinking-token usage down. Blank = provider default */
        String reasoningEffort,

        /* Where the policy documents live */
        @NotBlank String knowledgeBaseLocation,

        /* Token limits */
        @Positive int maxInputTokens,
        @Positive int maxOutputTokens,
        @Positive int maxContextChunks,
        @Positive int maxHistoryTokens,

        /* Retrieval */
        @Positive int topK,
        @DecimalMin("0.0") @DecimalMax("1.0") double similarityThreshold,
        /* Two chunks whose embeddings are at least this similar are treated as duplicates */
        @DecimalMin("0.0") @DecimalMax("1.0") double dedupSimilarityThreshold,

        /* Conversation memory: number of recent user/assistant exchanges sent to the LLM */
        @Positive int historyWindow,

        /* Baseline mode (experiment): how many chunks are sent, unfiltered */
        @Positive int baselineTopK,
        /* Enables POST /api/experiment/run (disable in production) */
        boolean experimentEnabled,

        @NotNull @Valid Pricing pricing,
        @NotNull @Valid Budget budget) {

    public record Pricing(
            @PositiveOrZero double inputCostPer1kTokens,
            @PositiveOrZero double outputCostPer1kTokens) {
    }

    public record Budget(
            @Positive long maxDailyTokensPerUser,
            @PositiveOrZero double maxDailyCostPerUser) {
    }

    public boolean isApiKeyConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public boolean isBaselineMode() {
        return "baseline".equalsIgnoreCase(mode);
    }
}
