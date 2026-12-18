package com.copart.chatbot.llm;

import java.util.List;

/** Chat-completion abstraction so the provider (Gemini, OpenAI, fake...) can be swapped by config. */
public interface LlmClient {

    /**
     * @param reasoningEffort provider thinking level ("minimal", "low", ...); null = provider default
     */
    LlmResponse chat(List<ChatMessage> messages, int maxOutputTokens, String reasoningEffort);
}
