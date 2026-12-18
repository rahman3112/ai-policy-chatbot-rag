package com.copart.chatbot.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnswerParserTest {

    private final List<String> context = List.of("Leave_Policy.txt", "Travel_Policy.txt");

    @Test
    void extractsCitedSourcesAndStripsTheSourcesLine() {
        AnswerParser.Parsed p = AnswerParser.parse(
                "You get 24 days of annual leave.\nSOURCES: Leave_Policy.txt", context);
        assertThat(p.answer()).isEqualTo("You get 24 days of annual leave.");
        assertThat(p.sources()).containsExactly("Leave_Policy.txt");
        assertThat(p.notFound()).isFalse();
    }

    @Test
    void ignoresSourcesThatWereNotInTheContext() {
        AnswerParser.Parsed p = AnswerParser.parse("Answer.\nSOURCES: Made_Up.txt, Travel_Policy.txt", context);
        assertThat(p.sources()).containsExactly("Travel_Policy.txt");
    }

    @Test
    void notFoundAnswerHasNoSources() {
        AnswerParser.Parsed p = AnswerParser.parse(PromptBuilder.NOT_FOUND + "\nSOURCES: Leave_Policy.txt", context);
        assertThat(p.notFound()).isTrue();
        assertThat(p.sources()).isEmpty();
    }
}
