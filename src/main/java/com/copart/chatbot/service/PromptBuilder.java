package com.copart.chatbot.service;

import com.copart.chatbot.llm.ChatMessage;
import com.copart.chatbot.rag.ScoredChunk;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Prompt construction. System message = grounding rules + optional conversation summary
 * + numbered context excerpts; then the controlled conversation history; then the user's question.
 */
@Component
public class PromptBuilder {

    public static final String NOT_FOUND =
            "I could not find that information in the available knowledge base.";

    static final String RULES = """
            You are a company policy assistant. Answer ONLY from the numbered context excerpts below.
            Rules:
            - If the excerpts do not contain the answer, reply exactly: "%s"
            - Never use outside knowledge or guess. Do not invent numbers.
            - Be concise: 1-3 sentences.
            - After the answer, on a new line, write "SOURCES:" followed by the file names of the excerpts you used, comma-separated.
            """.formatted(NOT_FOUND);

    public String rules() {
        return RULES;
    }

    public String contextBlock(List<ScoredChunk> chunks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            ScoredChunk c = chunks.get(i);
            sb.append('[').append(i + 1).append("] (source: ").append(c.source()).append(")\n")
              .append(c.text()).append("\n\n");
        }
        return sb.toString().strip();
    }

    public List<ChatMessage> build(String question, List<ScoredChunk> chunks, String summary,
                                   List<ChatMessage> history) {
        StringBuilder system = new StringBuilder(rules());
        if (summary != null && !summary.isBlank()) {
            system.append("\nConversation summary: ").append(summary).append('\n');
        }
        system.append("\nContext excerpts:\n").append(contextBlock(chunks));

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(system.toString()));
        messages.addAll(history);
        messages.add(ChatMessage.user(question));
        return messages;
    }
}
