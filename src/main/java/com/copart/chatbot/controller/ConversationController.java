package com.copart.chatbot.controller;

import com.copart.chatbot.exception.ConversationNotFoundException;
import com.copart.chatbot.memory.Conversation;
import com.copart.chatbot.memory.ConversationMessage;
import com.copart.chatbot.memory.ConversationStore;
import com.copart.chatbot.usage.UserIdResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** New / view history / clear conversation. Users can only see their own conversations. */
@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private static final String VALID_ID = "^[A-Za-z0-9_-]{1,64}$";

    public record ConversationView(String conversationId, Instant createdAt, List<ConversationMessage> messages) {
    }

    private final ConversationStore store;

    public ConversationController(ConversationStore store) {
        this.store = store;
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> create(HttpServletRequest http) {
        Conversation c = store.create(UserIdResolver.resolve(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("conversationId", c.id()));
    }

    @GetMapping("/{id}")
    public ConversationView get(@PathVariable String id, HttpServletRequest http) {
        Conversation c = store.find(validate(id), UserIdResolver.resolve(http))
                .orElseThrow(() -> new ConversationNotFoundException(id));
        return new ConversationView(c.id(), c.createdAt(), c.messages());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id, HttpServletRequest http) {
        if (!store.delete(validate(id), UserIdResolver.resolve(http))) {
            throw new ConversationNotFoundException(id);
        }
        return ResponseEntity.noContent().build();
    }

    private static String validate(String id) {
        if (!id.matches(VALID_ID)) {
            throw new IllegalArgumentException("Invalid conversation id");
        }
        return id;
    }
}
