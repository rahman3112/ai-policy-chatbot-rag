package com.copart.chatbot.service;

import com.copart.chatbot.dto.ChatRequest;
import com.copart.chatbot.dto.ChatResponse;
import com.copart.chatbot.llm.LlmException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Token-optimization experiment: asks the 20 validation questions as ONE multi-turn conversation,
 * once in baseline mode and once in optimized mode, and compares average tokens and cost.
 * Results are also written to target/experiment-results.json.
 */
@Service
public class ExperimentService {

    private static final Logger log = LoggerFactory.getLogger(ExperimentService.class);
    private static final Pattern QUESTION = Pattern.compile("^\\s*\\d+\\.\\s+(.+?)(\\s*\\(Expected: not found\\))?\\s*$");

    public record Question(String text, boolean expectNotFound) {
    }

    public record Row(String question, boolean expectNotFound, String answer, List<String> sources,
                      int inputTokens, int outputTokens, int totalTokens, double estimatedCost,
                      boolean llmCalled, int contextTokens, int historyTokens, String error) {
    }

    private final ChatService chatService;
    private final ObjectMapper mapper;

    public ExperimentService(ChatService chatService, ObjectMapper mapper) {
        this.chatService = chatService;
        this.mapper = mapper;
    }

    /** modes: "both" (default), "baseline" or "optimized". limit: run only the first N questions (0 = all). */
    public Map<String, Object> run(long delayMs, String modes, int limit) {
        List<Question> questions = loadQuestions();
        if (limit > 0 && limit < questions.size()) {
            questions = questions.subList(0, limit);
        }
        boolean runBaseline = !"optimized".equalsIgnoreCase(modes);
        boolean runOptimized = !"baseline".equalsIgnoreCase(modes);
        Map<String, Object> baseline = runBaseline ? runMode(questions, true, delayMs) : null;
        Map<String, Object> optimized = runOptimized ? runMode(questions, false, delayMs) : null;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("questions", questions.size());
        Map<String, Object> details = new LinkedHashMap<>();
        if (baseline != null) {
            result.put("baseline", summary(baseline));
            details.put("baseline", baseline.get("rows"));
        }
        if (optimized != null) {
            result.put("optimized", summary(optimized));
            details.put("optimized", optimized.get("rows"));
        }
        if (baseline != null && optimized != null) {
            result.put("reductionPercent", reduction(summary(baseline), summary(optimized)));
        }
        result.put("details", details);
        save(result);
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> summary(Map<String, Object> modeResult) {
        return (Map<String, Object>) modeResult.get("summary");
    }

    private Map<String, Object> runMode(List<Question> questions, boolean baseline, long delayMs) {
        String mode = baseline ? "baseline" : "optimized";
        String userId = "experiment:" + mode;
        String conversationId = null;
        List<Row> rows = new ArrayList<>();

        for (Question q : questions) {
            try {
                log.info("[{}] experiment question {}/{}", mode, rows.size() + 1, questions.size());
                ChatResponse r = chatService.chat(new ChatRequest(conversationId, q.text()), userId, baseline, false);
                conversationId = r.conversationId();
                rows.add(new Row(q.text(), q.expectNotFound(), r.answer(), r.sources(),
                        r.usage().inputTokens(), r.usage().outputTokens(), r.usage().totalTokens(),
                        r.usage().estimatedCost(), r.usage().breakdown().llmCalled(),
                        r.usage().breakdown().contextTokens(), r.usage().breakdown().historyTokens(), null));
            } catch (LlmException e) {
                log.warn("[{}] question failed: {}", mode, e.getMessage());
                rows.add(new Row(q.text(), q.expectNotFound(), null, List.of(), 0, 0, 0, 0, false, 0, 0,
                        e.getMessage()));
            }
            sleep(delayMs);
        }

        List<Row> ok = rows.stream().filter(r -> r.error() == null).toList();
        int n = Math.max(1, ok.size());
        long notFoundCorrect = ok.stream()
                .filter(r -> r.expectNotFound() && PromptBuilder.NOT_FOUND.equals(r.answer())).count();
        long falseNotFound = ok.stream()
                .filter(r -> !r.expectNotFound() && PromptBuilder.NOT_FOUND.equals(r.answer())).count();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("requests", ok.size());
        summary.put("errors", rows.size() - ok.size());
        summary.put("llmCalls", ok.stream().filter(Row::llmCalled).count());
        summary.put("avgInputTokens", round(ok.stream().mapToInt(Row::inputTokens).sum() / (double) n, 1));
        summary.put("avgOutputTokens", round(ok.stream().mapToInt(Row::outputTokens).sum() / (double) n, 1));
        summary.put("avgTotalTokens", round(ok.stream().mapToInt(Row::totalTokens).sum() / (double) n, 1));
        summary.put("avgContextTokens", round(ok.stream().mapToInt(Row::contextTokens).sum() / (double) n, 1));
        summary.put("avgHistoryTokens", round(ok.stream().mapToInt(Row::historyTokens).sum() / (double) n, 1));
        summary.put("avgCostPerRequest", round(ok.stream().mapToDouble(Row::estimatedCost).sum() / n, 8));
        summary.put("totalCost", round(ok.stream().mapToDouble(Row::estimatedCost).sum(), 8));
        summary.put("unsupportedCorrectlyRefused", notFoundCorrect + " / "
                + ok.stream().filter(Row::expectNotFound).count());
        summary.put("supportedQuestionsWronglyRefused", falseNotFound);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", summary);
        result.put("rows", rows);
        return result;
    }

    private static Map<String, Object> reduction(Map<String, Object> base, Map<String, Object> opt) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (String key : List.of("avgInputTokens", "avgOutputTokens", "avgTotalTokens", "avgCostPerRequest")) {
            double b = ((Number) base.get(key)).doubleValue();
            double o = ((Number) opt.get(key)).doubleValue();
            r.put(key, b == 0 ? 0 : round((b - o) * 100 / b, 1));
        }
        return r;
    }

    List<Question> loadQuestions() {
        try {
            String text = new ClassPathResource("experiment/RAG_Validation_Questions.txt")
                    .getContentAsString(StandardCharsets.UTF_8);
            List<Question> questions = new ArrayList<>();
            for (String line : text.lines().toList()) {
                Matcher m = QUESTION.matcher(line);
                if (m.matches()) {
                    questions.add(new Question(m.group(1).strip(), m.group(2) != null));
                }
            }
            return questions;
        } catch (IOException e) {
            throw new IllegalStateException("Could not read experiment questions", e);
        }
    }

    private void save(Map<String, Object> result) {
        try {
            Path out = Path.of("target", "experiment-results.json");
            Files.createDirectories(out.getParent());
            mapper.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(out.toFile(), result);
            log.info("Experiment results written to {}", out.toAbsolutePath());
        } catch (IOException e) {
            log.warn("Could not save experiment results: {}", e.getMessage());
        }
    }

    private static void sleep(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static double round(double v, int places) {
        double f = Math.pow(10, places);
        return Math.round(v * f) / f;
    }
}
