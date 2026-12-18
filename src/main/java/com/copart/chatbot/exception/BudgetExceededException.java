package com.copart.chatbot.exception;

import java.time.ZonedDateTime;

/** Thrown BEFORE the LLM call when a user's daily token or cost budget is used up. */
public class BudgetExceededException extends RuntimeException {

    private final String limitType;
    private final double used;
    private final double limit;
    private final ZonedDateTime resetsAt;

    public BudgetExceededException(String limitType, double used, double limit, ZonedDateTime resetsAt, String message) {
        super(message);
        this.limitType = limitType;
        this.used = used;
        this.limit = limit;
        this.resetsAt = resetsAt;
    }

    public String limitType() {
        return limitType;
    }

    public double used() {
        return used;
    }

    public double limit() {
        return limit;
    }

    public ZonedDateTime resetsAt() {
        return resetsAt;
    }
}
