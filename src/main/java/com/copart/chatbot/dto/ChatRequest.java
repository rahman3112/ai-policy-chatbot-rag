package com.copart.chatbot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /api/chat body. conversationId is optional: omit it to start a new conversation. */
public record ChatRequest(
        @Size(max = 64)
        @Pattern(regexp = "^[A-Za-z0-9_-]*$", message = "may only contain letters, digits, '-' and '_'")
        String conversationId,

        @NotBlank
        @Size(max = 1000, message = "must be at most 1000 characters")
        String message) {
}
