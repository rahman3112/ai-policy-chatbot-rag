package com.copart.chatbot.cost;

import com.copart.chatbot.config.AiProperties;
import com.copart.chatbot.exception.BudgetExceededException;
import com.copart.chatbot.usage.UsageStats;
import com.copart.chatbot.usage.UsageTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;

/**
 * Daily per-user token and cost budget. Checked BEFORE calling the LLM:
 * blocks if today's usage already reached the limit, or if this request's estimated input would cross it.
 * (Output can overshoot by at most ai.max-output-tokens, which is itself capped.)
 * Blocked requests are recorded and never reach the LLM.
 */
@Service
public class BudgetService {

    private static final Logger log = LoggerFactory.getLogger(BudgetService.class);

    private final AiProperties ai;
    private final UsageTracker tracker;
    private final CostCalculator cost;
    private final Clock clock;

    public BudgetService(AiProperties ai, UsageTracker tracker, CostCalculator cost, Clock clock) {
        this.ai = ai;
        this.tracker = tracker;
        this.cost = cost;
        this.clock = clock;
    }

    public void check(String userId, int estimatedInputTokens) {
        UsageStats.Snapshot today = tracker.today(userId).snapshot();
        long maxTokens = ai.budget().maxDailyTokensPerUser();
        double maxCost = ai.budget().maxDailyCostPerUser();

        if (today.totalTokens() >= maxTokens || today.totalTokens() + estimatedInputTokens > maxTokens) {
            block(userId, "TOKENS", today.totalTokens(), maxTokens,
                    "Your daily AI budget has been reached: " + today.totalTokens() + " of " + maxTokens
                            + " tokens used today. The budget resets at midnight.");
        }
        double estimatedCost = cost.estimate(estimatedInputTokens, 0);
        if (today.estimatedCost() >= maxCost || today.estimatedCost() + estimatedCost > maxCost) {
            block(userId, "COST", today.estimatedCost(), maxCost,
                    "Your daily AI budget has been reached: estimated cost " + today.estimatedCost() + " of "
                            + maxCost + " used today. The budget resets at midnight.");
        }
    }

    private void block(String userId, String type, double used, double limit, String message) {
        tracker.recordBlocked(userId, "DAILY_BUDGET_" + type);
        log.warn("Blocked request for {}: daily {} budget reached ({} / {})", userId, type, used, limit);
        ZonedDateTime resetsAt = LocalDate.now(clock).plusDays(1).atStartOfDay(clock.getZone());
        throw new BudgetExceededException(type, used, limit, resetsAt, message);
    }
}
