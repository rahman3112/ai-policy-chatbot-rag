package com.copart.chatbot.llm;

import java.util.List;

/** Chat-completion abstraction so the provider (Gemini, OpenAI, fake...) can be swapped by config. */
public interface LlmClient {

    LlmResponse chat(List<ChatMessage> messages, int maxOutputTokens);
}
