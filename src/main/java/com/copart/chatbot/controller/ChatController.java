package com.copart.chatbot.controller;

import com.copart.chatbot.dto.ChatRequest;
import com.copart.chatbot.dto.ChatResponse;
import com.copart.chatbot.service.ChatService;
import com.copart.chatbot.usage.UserIdResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping
    public ChatResponse chat(@Valid @RequestBody ChatRequest request, HttpServletRequest http) {
        return chatService.chat(request, UserIdResolver.resolve(http));
    }
}
