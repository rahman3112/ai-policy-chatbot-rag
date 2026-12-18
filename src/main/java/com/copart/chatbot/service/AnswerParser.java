package com.copart.chatbot.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits the model output into answer text + cited sources.
 * Only file names that were actually in the context are accepted (the model can't invent sources).
 * A "not found" answer always returns no sources.
 */
public final class AnswerParser {

    public record Parsed(String answer, List<String> sources, boolean notFound) {
    }

    private static final Pattern SOURCES_LINE = Pattern.compile("(?im)^\\s*\\**SOURCES?\\**\\s*:\\s*(.*)$");

    private AnswerParser() {
    }

    public static Parsed parse(String raw, List<String> contextSources) {
        String text = raw == null ? "" : raw.strip();
        List<String> cited = new ArrayList<>();

        Matcher m = SOURCES_LINE.matcher(text);
        if (m.find()) {
            for (String s : m.group(1).split("[,;]")) {
                String name = s.replaceAll("[\\[\\]`*\"']", "").strip();
                if (contextSources.contains(name) && !cited.contains(name)) {
                    cited.add(name);
                }
            }
            text = text.substring(0, m.start()).strip();
        }

        if (text.isEmpty() || text.toLowerCase(Locale.ROOT).contains("could not find that information")) {
            return new Parsed(PromptBuilder.NOT_FOUND, List.of(), true);
        }
        if (cited.isEmpty()) {
            cited = contextSources.stream().distinct().toList(); // model forgot to cite: fall back to context
        }
        return new Parsed(text, cited, false);
    }
}
