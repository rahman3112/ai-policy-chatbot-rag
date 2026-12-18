package com.copart.chatbot.llm;

/**
 * Answer text plus the token counts reported by the provider.
 * A value of -1 means the provider did not report it (we then fall back to our own estimate).
 */
public record LlmResponse(String content, int inputTokens, int outputTokens) {
}
