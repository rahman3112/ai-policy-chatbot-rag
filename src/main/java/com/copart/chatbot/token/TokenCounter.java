package com.copart.chatbot.token;

import com.copart.chatbot.llm.ChatMessage;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Counts tokens locally BEFORE calling the LLM, so prompts can be trimmed to the configured limits.
 * Uses the cl100k_base tokenizer: an estimate for Gemini (its tokenizer differs slightly).
 * Actual billed tokens come from the provider's usage field after the call.
 */
@Component
public class TokenCounter {

    /** Approximate per-message overhead (role markers, separators). */
    private static final int MESSAGE_OVERHEAD = 4;

    private final Encoding encoding =
            Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);

    public int count(String text) {
        return (text == null || text.isEmpty()) ? 0 : encoding.countTokens(text);
    }

    public int count(ChatMessage message) {
        return count(message.content()) + MESSAGE_OVERHEAD;
    }

    public int count(List<ChatMessage> messages) {
        return messages.stream().mapToInt(this::count).sum();
    }
}
