package com.copart.chatbot.usage;

import com.copart.chatbot.dto.Usage;

/** Thread-safe accumulator of token usage. */
public class UsageStats {

    public record Snapshot(
            long requests,
            long llmCalls,
            long answeredWithoutLlm,
            long blockedRequests,
            long inputTokens,
            long outputTokens,
            long totalTokens,
            double estimatedCost,
            Breakdown breakdown,
            Averages averagePerLlmCall) {
    }

    /** Where the input tokens went. */
    public record Breakdown(long systemPromptTokens, long contextTokens, long historyTokens, long questionTokens,
                            long duplicateChunksRemoved, long historyMessagesOmitted) {
    }

    public record Averages(double inputTokens, double outputTokens, double totalTokens, double estimatedCost) {
    }

    private long requests;
    private long llmCalls;
    private long answeredWithoutLlm;
    private long blocked;
    private long inputTokens;
    private long outputTokens;
    private double cost;
    private long systemTokens;
    private long contextTokens;
    private long historyTokens;
    private long questionTokens;
    private long duplicatesRemoved;
    private long historyOmitted;

    public synchronized void add(Usage u) {
        requests++;
        if (u.breakdown() == null || u.breakdown().llmCalled()) {
            llmCalls++;
        } else {
            answeredWithoutLlm++;
        }
        inputTokens += u.inputTokens();
        outputTokens += u.outputTokens();
        cost += u.estimatedCost();
        if (u.breakdown() != null) {
            systemTokens += u.breakdown().systemPromptTokens();
            contextTokens += u.breakdown().contextTokens();
            historyTokens += u.breakdown().historyTokens();
            questionTokens += u.breakdown().questionTokens();
            duplicatesRemoved += u.breakdown().duplicatesRemoved();
            historyOmitted += u.breakdown().historyMessagesOmitted();
        }
    }

    public synchronized void addBlocked() {
        blocked++;
    }

    public synchronized Snapshot snapshot() {
        long total = inputTokens + outputTokens;
        Averages avg = llmCalls == 0
                ? new Averages(0, 0, 0, 0)
                : new Averages(round(inputTokens / (double) llmCalls, 1), round(outputTokens / (double) llmCalls, 1),
                round(total / (double) llmCalls, 1), round(cost / llmCalls, 8));
        return new Snapshot(requests, llmCalls, answeredWithoutLlm, blocked, inputTokens, outputTokens, total,
                round(cost, 8),
                new Breakdown(systemTokens, contextTokens, historyTokens, questionTokens, duplicatesRemoved, historyOmitted),
                avg);
    }

    private static double round(double v, int places) {
        double f = Math.pow(10, places);
        return Math.round(v * f) / f;
    }
}
