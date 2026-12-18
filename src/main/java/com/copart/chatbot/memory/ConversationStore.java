package com.copart.chatbot.memory;

import com.copart.chatbot.exception.ConversationNotFoundException;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory conversation storage. A conversation belongs to the user who created it;
 * other users get "not found" (no information leak). Redis/DB would replace this in production.
 */
@Component
public class ConversationStore {

    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();

    public Conversation create(String userId) {
        Conversation c = new Conversation(UUID.randomUUID().toString(), userId);
        conversations.put(c.id(), c);
        return c;
    }

    public Conversation getOrCreate(String id, String userId) {
        Conversation c = conversations.computeIfAbsent(id, key -> new Conversation(key, userId));
        if (!c.userId().equals(userId)) {
            throw new ConversationNotFoundException(id);
        }
        return c;
    }

    public Optional<Conversation> find(String id, String userId) {
        return Optional.ofNullable(conversations.get(id)).filter(c -> c.userId().equals(userId));
    }

    public boolean delete(String id, String userId) {
        return find(id, userId).map(c -> conversations.remove(id) != null).orElse(false);
    }
}
