package com.copart.chatbot.rag;

/** A raw knowledge-base file: its filename (used as the source reference) and text. */
public record SourceDocument(String fileName, String content) {
}
