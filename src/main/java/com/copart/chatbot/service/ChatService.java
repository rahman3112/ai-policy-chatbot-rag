package com.copart.chatbot.service;

import com.copart.chatbot.config.AiProperties;
import com.copart.chatbot.cost.BudgetService;
import com.copart.chatbot.cost.CostCalculator;
import com.copart.chatbot.dto.ChatRequest;
import com.copart.chatbot.dto.ChatResponse;
import com.copart.chatbot.dto.Usage;
import com.copart.chatbot.llm.LlmClient;
import com.copart.chatbot.llm.LlmResponse;
import com.copart.chatbot.memory.Conversation;
import com.copart.chatbot.memory.ConversationMessage;
import com.copart.chatbot.memory.ConversationStore;
import com.copart.chatbot.memory.HistoryManager;
import com.copart.chatbot.rag.ContextFilter;
import com.copart.chatbot.rag.Retriever;
import com.copart.chatbot.rag.ScoredChunk;
import com.copart.chatbot.token.TokenCounter;
import com.copart.chatbot.usage.UsageTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Orchestrates one chat turn:
 *
 *   budget pre-check -> query cleanup -> vector search (top K, threshold) -> dedup + cap
 *   -> history window/summary -> enforce max-input-tokens -> budget check -> LLM (max-output-tokens)
 *   -> answer + sources -> usage/cost recorded
 *
 * Rate limiting happens earlier, in RateLimitFilter.
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final int SHORT_FOLLOW_UP_WORDS = 6;

    private final AiProperties ai;
    private final Retriever retriever;
    private final ContextFilter contextFilter;
    private final PromptBuilder promptBuilder;
    private final PromptBudgeter budgeter;
    private final HistoryManager historyManager;
    private final ConversationStore conversations;
    private final BudgetService budget;
    private final UsageTracker usageTracker;
    private final LlmClient llm;
    private final TokenCounter tokens;
    private final CostCalculator cost;

    public ChatService(AiProperties ai, Retriever retriever, ContextFilter contextFilter,
                       PromptBuilder promptBuilder, PromptBudgeter budgeter, HistoryManager historyManager,
                       ConversationStore conversations, BudgetService budget, UsageTracker usageTracker,
                       LlmClient llm, TokenCounter tokens, CostCalculator cost) {
        this.ai = ai;
        this.retriever = retriever;
        this.contextFilter = contextFilter;
        this.promptBuilder = promptBuilder;
        this.budgeter = budgeter;
        this.historyManager = historyManager;
        this.conversations = conversations;
        this.budget = budget;
        this.usageTracker = usageTracker;
        this.llm = llm;
        this.tokens = tokens;
        this.cost = cost;
    }

    /** Normal entry point: mode from configuration, budgets enforced. */
    public ChatResponse chat(ChatRequest request, String userId) {
        return chat(request, userId, ai.isBaselineMode(), true);
    }

    /** baseline=true disables the optimizations (experiment only); enforceBudget=false is used by the experiment. */
    public ChatResponse chat(ChatRequest request, String userId, boolean baseline, boolean enforceBudget) {
        Conversation conversation = (request.conversationId() == null || request.conversationId().isBlank())
                ? conversations.create(userId)
                : conversations.getOrCreate(request.conversationId(), userId);
        String mode = baseline ? "baseline" : "optimized";
        String question = Retriever.cleanQuery(request.message());

        if (enforceBudget) {
            budget.check(userId, 0); // already over budget? stop before spending even an embedding call
        }

        // ---- Retrieval ----
        List<ConversationMessage> past = conversation.messages();
        String retrievalQuery = retrievalQuery(question, past);
        List<ScoredChunk> retrieved = baseline
                ? retriever.retrieve(retrievalQuery, ai.baselineTopK(), 0.0)
                : retriever.retrieve(retrievalQuery, ai.topK(), ai.similarityThreshold());
        ContextFilter.Result filtered = baseline
                ? new ContextFilter.Result(retrieved, 0)
                : contextFilter.filter(retrieved, ai.maxContextChunks(), ai.dedupSimilarityThreshold());
        int questionTokens = tokens.count(question);

        // Nothing relevant: answer "not found" WITHOUT calling the LLM (no hallucination, zero LLM tokens).
        if (filtered.kept().isEmpty()) {
            Usage usage = new Usage(0, 0, 0, 0.0, new Usage.Breakdown(mode, 0, 0, 0, questionTokens,
                    retrieved.size(), 0, filtered.duplicatesRemoved(), 0, 0, 0, false, false));
            return finish(conversation, userId, question, PromptBuilder.NOT_FOUND, List.of(), usage);
        }

        // ---- History + token budget ----
        HistoryManager.HistoryResult history = historyManager.build(past, baseline);
        PromptBudgeter.BudgetedPrompt prompt = budgeter.fit(question, filtered.kept(), history.summary(),
                history.messages(), baseline ? Integer.MAX_VALUE : ai.maxInputTokens());
        int maxOutput = baseline ? ai.maxOutputTokens() * 2 : ai.maxOutputTokens();

        if (enforceBudget) {
            budget.check(userId, prompt.estimatedInputTokens());
        }

        // ---- LLM ----
        // Optimized mode limits hidden "thinking" tokens (billed as output); baseline uses the provider default.
        LlmResponse response = llm.chat(prompt.messages(), maxOutput, baseline ? null : ai.reasoningEffort());
        int inputTokens = response.inputTokens() >= 0 ? response.inputTokens() : prompt.estimatedInputTokens();
        int outputTokens = response.outputTokens() >= 0 ? response.outputTokens() : tokens.count(response.content());

        List<String> contextSources = prompt.chunks().stream().map(ScoredChunk::source).distinct().toList();
        AnswerParser.Parsed parsed = AnswerParser.parse(response.content(), contextSources);

        Usage usage = new Usage(inputTokens, outputTokens, inputTokens + outputTokens,
                cost.estimate(inputTokens, outputTokens),
                new Usage.Breakdown(mode,
                        tokens.count(promptBuilder.rules()),
                        tokens.count(promptBuilder.contextBlock(prompt.chunks())),
                        tokens.count(prompt.history()) + tokens.count(prompt.summary()),
                        questionTokens,
                        retrieved.size(),
                        prompt.chunks().size(),
                        filtered.duplicatesRemoved(),
                        prompt.chunksTrimmed(),
                        prompt.history().size(),
                        history.messagesOmitted() + prompt.historyMessagesTrimmed(),
                        prompt.summary() != null,
                        true));

        log.info("[{}] conv={} retrieved={} sent={} dupes={} historySent={} omitted={} in={} out={}",
                mode, conversation.id(), retrieved.size(), prompt.chunks().size(), filtered.duplicatesRemoved(),
                prompt.history().size(), usage.breakdown().historyMessagesOmitted(), inputTokens, outputTokens);
        return finish(conversation, userId, question, parsed.answer(), parsed.sources(), usage);
    }

    private ChatResponse finish(Conversation conversation, String userId, String question, String answer,
                                List<String> sources, Usage usage) {
        conversation.add("user", question);
        conversation.add("assistant", answer);
        usageTracker.recordRequest(userId, usage);
        return new ChatResponse(conversation.id(), answer, sources, usage);
    }

    /**
     * Query cleanup for follow-ups: a short question like "and sick leave?" means little on its own,
     * so it is searched together with the previous user question.
     */
    static String retrievalQuery(String question, List<ConversationMessage> past) {
        if (question.split("\\s+").length > SHORT_FOLLOW_UP_WORDS) {
            return question;
        }
        for (int i = past.size() - 1; i >= 0; i--) {
            if ("user".equals(past.get(i).role())) {
                return past.get(i).content() + " " + question;
            }
        }
        return question;
    }
}
