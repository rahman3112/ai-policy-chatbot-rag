package com.copart.chatbot.memory;

import java.time.Instant;

public record ConversationMessage(String role, String content, Instant timestamp) {
}
