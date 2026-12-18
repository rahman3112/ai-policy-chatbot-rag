package com.copart.chatbot.memory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Full conversation history (kept for GET /api/conversations/{id}); only part of it is sent to the LLM. */
public class Conversation {

    private final String id;
    private final String userId;
    private final Instant createdAt = Instant.now();
    private final List<ConversationMessage> messages = new ArrayList<>();

    public Conversation(String id, String userId) {
        this.id = id;
        this.userId = userId;
    }

    public synchronized void add(String role, String content) {
        messages.add(new ConversationMessage(role, content, Instant.now()));
    }

    public synchronized List<ConversationMessage> messages() {
        return List.copyOf(messages);
    }

    public String id() {
        return id;
    }

    public String userId() {
        return userId;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
