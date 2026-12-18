package com.copart.chatbot.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Request-rate limit. Separate from the daily token/cost budget in {@link AiProperties}. */
@Validated
@ConfigurationProperties(prefix = "rate-limit")
public record RateLimitProperties(@Positive int requestsPerMinute) {
}
