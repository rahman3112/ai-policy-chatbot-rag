package com.copart.chatbot.controller;

import com.copart.chatbot.config.AiProperties;
import com.copart.chatbot.config.RateLimitProperties;
import com.copart.chatbot.usage.UsageStats;
import com.copart.chatbot.usage.UsageTracker;
import com.copart.chatbot.usage.UserIdResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * GET /api/usage: totals since startup (top-level fields match the assignment example),
 * a breakdown of where input tokens went, the caller's usage today vs. budget, and recent blocked requests.
 */
@RestController
@RequestMapping("/api/usage")
public class UsageController {

    private final UsageTracker tracker;
    private final AiProperties ai;
    private final RateLimitProperties rateLimit;

    public UsageController(UsageTracker tracker, AiProperties ai, RateLimitProperties rateLimit) {
        this.tracker = tracker;
        this.ai = ai;
        this.rateLimit = rateLimit;
    }

    @GetMapping
    public Map<String, Object> usage(HttpServletRequest http) {
        UsageStats.Snapshot total = tracker.total();
        String userId = UserIdResolver.resolve(http);
        UsageStats.Snapshot mine = tracker.today(userId).snapshot();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("requests", total.requests());
        body.put("inputTokens", total.inputTokens());
        body.put("outputTokens", total.outputTokens());
        body.put("totalTokens", total.totalTokens());
        body.put("estimatedCost", total.estimatedCost());
        body.put("llmCalls", total.llmCalls());
        body.put("answeredWithoutLlm", total.answeredWithoutLlm());
        body.put("blockedRequests", total.blockedRequests());
        body.put("inputTokenBreakdown", total.breakdown());
        body.put("averagePerLlmCall", total.averagePerLlmCall());

        Map<String, Object> me = new LinkedHashMap<>();
        me.put("userId", userId);
        me.put("today", mine);
        me.put("remainingTokens", Math.max(0, ai.budget().maxDailyTokensPerUser() - mine.totalTokens()));
        me.put("remainingCost", Math.max(0, ai.budget().maxDailyCostPerUser() - mine.estimatedCost()));
        body.put("currentUser", me);

        body.put("limits", Map.of(
                "mode", ai.mode(),
                "maxInputTokens", ai.maxInputTokens(),
                "maxOutputTokens", ai.maxOutputTokens(),
                "maxContextChunks", ai.maxContextChunks(),
                "maxHistoryTokens", ai.maxHistoryTokens(),
                "maxDailyTokensPerUser", ai.budget().maxDailyTokensPerUser(),
                "maxDailyCostPerUser", ai.budget().maxDailyCostPerUser(),
                "requestsPerMinute", rateLimit.requestsPerMinute()));
        body.put("perUserToday", tracker.todayByUser());
        body.put("recentBlocked", tracker.recentBlocked());
        return body;
    }
}
