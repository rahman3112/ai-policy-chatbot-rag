package com.copart.chatbot.controller;

import com.copart.chatbot.config.AiProperties;
import com.copart.chatbot.service.ExperimentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * POST /api/experiment/run?delayMs=4000 : runs baseline vs optimized on the 20 validation questions.
 * Disabled unless ai.experiment-enabled=true. Bypasses the per-user budget (it's an admin/benchmark task);
 * delayMs spaces out calls to stay within the provider's free-tier rate limit.
 */
@RestController
@RequestMapping("/api/experiment")
public class ExperimentController {

    private final ExperimentService experiment;
    private final AiProperties ai;

    public ExperimentController(ExperimentService experiment, AiProperties ai) {
        this.experiment = experiment;
        this.ai = ai;
    }

    @PostMapping("/run")
    public ResponseEntity<Map<String, Object>> run(@RequestParam(defaultValue = "4000") long delayMs,
                                                   @RequestParam(defaultValue = "both") String modes,
                                                   @RequestParam(defaultValue = "0") int limit) {
        if (!ai.experimentEnabled()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Experiment endpoint disabled"));
        }
        return ResponseEntity.ok(experiment.run(Math.max(0, Math.min(delayMs, 30_000)), modes, limit));
    }
}
