package com.copart.chatbot.rag;

/** A retrievable piece of a document. tokens = estimated token count of text. */
public record DocumentChunk(String id, String source, String text, int tokens) {
}
