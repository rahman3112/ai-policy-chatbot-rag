package com.copart.chatbot.dto;

/**
 * Token usage for one request. The first four fields match the assignment's example response;
 * the breakdown shows where the input tokens went and what the optimizations removed.
 */
public record Usage(
        int inputTokens,
        int outputTokens,
        int totalTokens,
        double estimatedCost,
        Breakdown breakdown) {

    public record Breakdown(
            String mode,
            int systemPromptTokens,
            int contextTokens,
            int historyTokens,
            int questionTokens,
            int chunksRetrieved,
            int chunksSentToLlm,
            int duplicatesRemoved,
            int chunksTrimmedForTokenLimit,
            int historyMessagesSent,
            int historyMessagesOmitted,
            boolean summaryUsed,
            boolean llmCalled) {
    }

    /** Convenience for tests / synthetic records. */
    public static Usage of(int inputTokens, int outputTokens, double estimatedCost) {
        return new Usage(inputTokens, outputTokens, inputTokens + outputTokens, estimatedCost,
                new Breakdown("optimized", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, true));
    }
}
