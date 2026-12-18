package com.copart.chatbot.rag;

import com.copart.chatbot.token.TokenCounter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Step 2: split documents into chunks.
 *
 * Strategy: the policy files are one fact per line ("Annual Leave: ..."), so each line becomes a chunk,
 * prefixed with the document title so the chunk still makes sense on its own
 * (e.g. "Employee Leave Policy - Annual Leave: ..."). Lines longer than MAX_CHUNK_TOKENS are split
 * at sentence boundaries. Boilerplate lines ("Purpose:", "Important: fictional...") are skipped
 * because they appear in every file and would only waste tokens and pollute retrieval.
 */
@Component
public class Chunker {

    static final int MAX_CHUNK_TOKENS = 200;
    private static final List<String> BOILERPLATE_PREFIXES = List.of("purpose:", "important:");

    private final TokenCounter tokenCounter;

    public Chunker(TokenCounter tokenCounter) {
        this.tokenCounter = tokenCounter;
    }

    public List<DocumentChunk> chunk(SourceDocument doc) {
        List<String> lines = doc.content().lines()
                .map(String::strip)
                .filter(l -> !l.isEmpty())
                .toList();
        if (lines.isEmpty()) {
            return List.of();
        }

        String title = lines.get(0);
        List<DocumentChunk> chunks = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            if (isBoilerplate(line)) {
                continue;
            }
            for (String piece : splitIfTooLong(line)) {
                String text = title + " - " + piece;
                chunks.add(new DocumentChunk(doc.fileName() + "#" + (chunks.size() + 1),
                        doc.fileName(), text, tokenCounter.count(text)));
            }
        }
        return chunks;
    }

    private boolean isBoilerplate(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        return BOILERPLATE_PREFIXES.stream().anyMatch(lower::startsWith);
    }

    private List<String> splitIfTooLong(String line) {
        if (tokenCounter.count(line) <= MAX_CHUNK_TOKENS) {
            return List.of(line);
        }
        List<String> pieces = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String sentence : line.split("(?<=[.!?])\\s+")) {
            if (current.length() > 0 && tokenCounter.count(current + " " + sentence) > MAX_CHUNK_TOKENS) {
                pieces.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) {
                current.append(' ');
            }
            current.append(sentence);
        }
        if (current.length() > 0) {
            pieces.add(current.toString());
        }
        return pieces;
    }
}
