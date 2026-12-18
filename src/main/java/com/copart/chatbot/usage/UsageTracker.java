package com.copart.chatbot.usage;

import com.copart.chatbot.dto.Usage;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/** Records usage overall and per user per day (the daily figures drive the budget check). */
@Component
public class UsageTracker {

    public record BlockedEvent(Instant at, String userId, String reason) {
    }

    private static final int MAX_BLOCKED_EVENTS = 50;

    private final Clock clock;
    private final UsageStats total = new UsageStats();
    private final Map<String, UsageStats> daily = new ConcurrentHashMap<>();
    private final Deque<BlockedEvent> recentBlocked = new ConcurrentLinkedDeque<>();

    public UsageTracker(Clock clock) {
        this.clock = clock;
    }

    public void recordRequest(String userId, Usage usage) {
        total.add(usage);
        today(userId).add(usage);
    }

    public void recordBlocked(String userId, String reason) {
        total.addBlocked();
        today(userId).addBlocked();
        recentBlocked.addFirst(new BlockedEvent(Instant.now(clock), userId, reason));
        while (recentBlocked.size() > MAX_BLOCKED_EVENTS) {
            recentBlocked.pollLast();
        }
    }

    public UsageStats today(String userId) {
        return daily.computeIfAbsent(key(userId, LocalDate.now(clock)), k -> new UsageStats());
    }

    public UsageStats.Snapshot total() {
        return total.snapshot();
    }

    public Map<String, UsageStats.Snapshot> todayByUser() {
        String suffix = "|" + LocalDate.now(clock);
        Map<String, UsageStats.Snapshot> result = new TreeMap<>();
        daily.forEach((k, v) -> {
            if (k.endsWith(suffix)) {
                result.put(k.substring(0, k.length() - suffix.length()), v.snapshot());
            }
        });
        return result;
    }

    public List<BlockedEvent> recentBlocked() {
        return new ArrayList<>(recentBlocked);
    }

    private static String key(String userId, LocalDate date) {
        return userId + "|" + date;
    }
}
