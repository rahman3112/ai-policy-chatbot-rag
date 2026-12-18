package com.copart.chatbot.ratelimit;

import com.copart.chatbot.config.RateLimitProperties;
import com.copart.chatbot.usage.UsageTracker;
import com.copart.chatbot.usage.UserIdResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Request-rate limit (default 10/minute per user or IP) using a Bucket4j token bucket.
 * Runs before any controller, so a rejected request costs nothing. Returns HTTP 429.
 * Separate from the daily token/cost budget (BudgetService).
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final RateLimitProperties props;
    private final UsageTracker tracker;
    private final ObjectMapper mapper;

    public RateLimitFilter(RateLimitProperties props, UsageTracker tracker, ObjectMapper mapper) {
        this.props = props;
        this.tracker = tracker;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/")
                || path.startsWith("/api/health")
                || path.startsWith("/api/experiment")
                || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String userId = UserIdResolver.resolve(request);
        Bucket bucket = buckets.computeIfAbsent(userId, k -> newBucket());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        if (probe.isConsumed()) {
            response.setHeader("X-RateLimit-Limit", String.valueOf(props.requestsPerMinute()));
            response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
            chain.doFilter(request, response);
            return;
        }

        long retryAfter = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1);
        tracker.recordBlocked(userId, "RATE_LIMIT");
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(retryAfter));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), Map.of(
                "error", "RATE_LIMIT_EXCEEDED",
                "message", "Too many requests: the limit is " + props.requestsPerMinute()
                        + " per minute. Try again in " + retryAfter + " seconds.",
                "retryAfterSeconds", retryAfter));
    }

    private Bucket newBucket() {
        int n = props.requestsPerMinute();
        return Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(n).refillGreedy(n, Duration.ofMinutes(1)).build())
                .build();
    }
}
