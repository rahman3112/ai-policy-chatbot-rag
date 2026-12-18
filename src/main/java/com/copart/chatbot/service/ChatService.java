package com.copart.chatbot.service;

import com.copart.chatbot.config.AiProperties;
import com.copart.chatbot.cost.CostCalculator;
import com.copart.chatbot.dto.ChatRequest;
import com.copart.chatbot.dto.ChatResponse;
import com.copart.chatbot.dto.Usage;
import com.copart.chatbot.llm.ChatMessage;
import com.copart.chatbot.llm.LlmClient;
import com.copart.chatbot.llm.LlmResponse;
import com.copart.chatbot.rag.ContextFilter;
import com.copart.chatbot.rag.Retriever;
import com.copart.chatbot.rag.ScoredChunk;
import com.copart.chatbot.token.TokenCounter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Orchestrates one chat turn:
 * question -> cleanup -> vector search (top K, threshold) -> dedup + cap -> prompt -> LLM -> answer + sources + usage.
 *
 * Conversation memory, token-budget trimming, daily budgets and rate limiting are added in the next steps.
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final AiProperties ai;
    private final Retriever retriever;
    private final ContextFilter contextFilter;
    private final PromptBuilder promptBuilder;
    private final LlmClient llm;
    private final TokenCounter tokens;
    private final CostCalculator cost;

    public ChatService(AiProperties ai, Retriever retriever, ContextFilter contextFilter,
                       PromptBuilder promptBuilder, LlmClient llm, TokenCounter tokens, CostCalculator cost) {
        this.ai = ai;
        this.retriever = retriever;
        this.contextFilter = contextFilter;
        this.promptBuilder = promptBuilder;
        this.llm = llm;
        this.tokens = tokens;
        this.cost = cost;
    }

    public ChatResponse chat(ChatRequest request) {
        String conversationId = (request.conversationId() == null || request.conversationId().isBlank())
                ? UUID.randomUUID().toString()
                : request.conversationId();
        String question = Retriever.cleanQuery(request.message());

        List<ScoredChunk> retrieved = retriever.retrieve(question, ai.topK(), ai.similarityThreshold());
        ContextFilter.Result filtered =
                contextFilter.filter(retrieved, ai.maxContextChunks(), ai.dedupSimilarityThreshold());
        List<ScoredChunk> context = filtered.kept();

        int questionTokens = tokens.count(question);

        // Nothing relevant in the knowledge base: answer "not found" WITHOUT calling the LLM.
        // This blocks hallucination and costs zero LLM tokens.
        if (context.isEmpty()) {
            log.info("No relevant chunks (retrieved={}), returning not-found without LLM call", retrieved.size());
            Usage usage = new Usage(0, 0, 0, 0.0, new Usage.Breakdown(
                    0, 0, 0, questionTokens, retrieved.size(), 0, filtered.duplicatesRemoved(), false));
            return new ChatResponse(conversationId, PromptBuilder.NOT_FOUND, List.of(), usage);
        }

        List<ChatMessage> history = List.of(); // conversation memory added in the next step
        List<ChatMessage> messages = promptBuilder.build(question, context, history);

        int systemTokens = tokens.count(promptBuilder.rules());
        int contextTokens = tokens.count(promptBuilder.contextBlock(context));
        int historyTokens = tokens.count(history);
        int estimatedInput = tokens.count(messages);

        LlmResponse response = llm.chat(messages, ai.maxOutputTokens());

        int inputTokens = response.inputTokens() >= 0 ? response.inputTokens() : estimatedInput;
        int outputTokens = response.outputTokens() >= 0 ? response.outputTokens() : tokens.count(response.content());

        List<String> contextSources = context.stream().map(ScoredChunk::source).distinct().toList();
        AnswerParser.Parsed parsed = AnswerParser.parse(response.content(), contextSources);

        Usage usage = new Usage(inputTokens, outputTokens, inputTokens + outputTokens,
                cost.estimate(inputTokens, outputTokens),
                new Usage.Breakdown(systemTokens, contextTokens, historyTokens, questionTokens,
                        retrieved.size(), context.size(), filtered.duplicatesRemoved(), true));

        log.info("Chat answered: chunks retrieved={} sent={} dupes={} inputTokens={} outputTokens={}",
                retrieved.size(), context.size(), filtered.duplicatesRemoved(), inputTokens, outputTokens);
        return new ChatResponse(conversationId, parsed.answer(), parsed.sources(), usage);
    }
}
