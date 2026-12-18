package com.copart.chatbot.llm;

import java.util.List;

/** Turns text into vectors. Result list is in the same order as the input list. */
public interface EmbeddingClient {

    List<float[]> embed(List<String> texts);
}
