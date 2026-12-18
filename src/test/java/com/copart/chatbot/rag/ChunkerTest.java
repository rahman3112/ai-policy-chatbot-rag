package com.copart.chatbot.rag;

import com.copart.chatbot.token.TokenCounter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkerTest {

    private final Chunker chunker = new Chunker(new TokenCounter());

    @Test
    void oneChunkPerFactLinePrefixedWithTitleAndBoilerplateSkipped() {
        SourceDocument doc = new SourceDocument("Leave_Policy.txt", """
                Employee Leave Policy
                Purpose: Fictional policy for the intern assignment.

                Annual Leave: Eligible employees receive 24 working days of annual leave per calendar year.
                Sick Leave: Eligible employees receive 12 working days of sick leave per calendar year.

                Important: This document is fictional and created only for the intern project.
                """);

        List<DocumentChunk> chunks = chunker.chunk(doc);

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0).text()).isEqualTo(
                "Employee Leave Policy - Annual Leave: Eligible employees receive 24 working days of annual leave per calendar year.");
        assertThat(chunks).allMatch(c -> c.source().equals("Leave_Policy.txt") && c.tokens() > 0);
    }

    @Test
    void veryLongLineIsSplitIntoSeveralChunks() {
        String longLine = "Rule: " + "Employees must follow this very detailed rule sentence. ".repeat(60);
        List<DocumentChunk> chunks = chunker.chunk(new SourceDocument("Long.txt", "Title\n" + longLine));
        assertThat(chunks.size()).isGreaterThan(1);
        assertThat(chunks).allMatch(c -> c.tokens() <= Chunker.MAX_CHUNK_TOKENS + 10);
    }
}
