package com.copart.chatbot.cost;

import com.copart.chatbot.config.AiProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Estimated cost from the configured per-1K-token prices. No provider pricing is hard-coded. */
@Component
public class CostCalculator {

    private final AiProperties ai;

    public CostCalculator(AiProperties ai) {
        this.ai = ai;
    }

    public double estimate(long inputTokens, long outputTokens) {
        BigDecimal in = BigDecimal.valueOf(inputTokens)
                .multiply(BigDecimal.valueOf(ai.pricing().inputCostPer1kTokens()))
                .divide(BigDecimal.valueOf(1000));
        BigDecimal out = BigDecimal.valueOf(outputTokens)
                .multiply(BigDecimal.valueOf(ai.pricing().outputCostPer1kTokens()))
                .divide(BigDecimal.valueOf(1000));
        return in.add(out).setScale(8, RoundingMode.HALF_UP).doubleValue();
    }
}
