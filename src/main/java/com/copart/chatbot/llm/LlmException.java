package com.copart.chatbot.llm;

/** Thrown when the LLM / embedding provider call fails. Mapped to HTTP 502 by the exception handler. */
public class LlmException extends RuntimeException {

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }

    public LlmException(String message) {
        super(message);
    }
}
