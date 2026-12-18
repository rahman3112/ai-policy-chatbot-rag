# AI Policy Chatbot — RAG + Conversation Memory + Rate Limiting + Token & Cost Controls

A Java / Spring Boot chatbot that answers employee questions **only** from a set of (fictional) company
policy documents, cites the source file for every answer, and **measurably controls** retrieval quality,
conversation size, token usage, request rate and LLM cost.

```
Q: How many annual leave days do I get?
A: Eligible employees receive 24 working days of annual leave per calendar year.
   sources: [Leave_Policy.txt]   usage: 227 in · 24 out · 251 tokens · $0.00013

Q: What is the company's current revenue?
A: I could not find that information in the available knowledge base.
   sources: []                    usage: 0 tokens — answered without calling the LLM
```

**Headline result (20 validation questions, one multi-turn conversation, real Gemini calls):**
the optimized pipeline uses **52% fewer input tokens, 51% fewer total tokens and 42% lower cost per request**
than the baseline, with the same answer accuracy (16/17 supported questions answered, 3/3 unsupported refused).

---

## Contents
1. [Features](#features)
2. [Tech stack](#tech-stack)
3. [Architecture](#architecture)
4. [Setup & run](#setup--run)
5. [Configuration](#configuration)
6. [API](#api)
7. [How each requirement is implemented](#how-each-requirement-is-implemented)
8. [Token / cost optimization experiment](#token--cost-optimization-experiment)
9. [Design decisions & trade-offs](#design-decisions--trade-offs)
10. [Testing](#testing)
11. [Security](#security)
12. [Limitations & next steps](#limitations--next-steps)
13. [Project structure](#project-structure)

---

## Features

| Area | What it does |
|---|---|
| **Chatbot** | New conversation, multi-turn questions, conversation history, clear conversation, source file references, token usage + estimated cost on every answer |
| **RAG** | Load → chunk → embed → in-memory vector store → top-K retrieval → similarity threshold → de-duplication → token budget → grounded prompt → answer |
| **Grounding** | Strict "answer only from context" prompt; questions with no relevant chunk are answered *"not found"* **without calling the LLM**; cited sources are validated against the context actually sent |
| **Conversation memory** | Last 5 exchanges verbatim + one-line summary of older questions; capped at `max-history-tokens` |
| **Token controls** | Every request is trimmed to `max-input-tokens` (history → summary → weakest chunks); output capped at `max-output-tokens`; hidden "thinking" tokens limited |
| **Cost controls** | Pricing in configuration; estimated cost per request; per-user **daily token and cost budget** enforced *before* the LLM call; blocked requests recorded |
| **Rate limiting** | Bucket4j token bucket, 10 requests/min per user or IP → HTTP 429 (separate control from the budget) |
| **Usage API** | `GET /api/usage`: totals, where input tokens went, averages, per-user daily usage vs. budget, recent blocked requests |
| **Experiment** | `POST /api/experiment/run` runs baseline vs. optimized on the 20 validation questions and reports the reduction |
| **UI** | Single-page chat at `http://localhost:8081/` with sources, per-answer token breakdown, history, budget meter, rate/budget warnings |

## Tech stack

| Component | Choice | Why |
|---|---|---|
| Language / framework | Java 17+, Spring Boot 3.5 | Required |
| LLM | **Gemini `gemini-3.5-flash-lite`** via Gemini's **OpenAI-compatible API** | Cheapest/fastest model is enough for 1–3 sentence grounded answers; free tier allows 500 req/day (vs. 20/day for Flash) |
| Embeddings | `gemini-embedding-001` (3072 dims) | Same provider and key |
| HTTP client | Spring `RestClient` on JDK `HttpClient` (own thin client) | Full control of request/usage fields; provider swap = config change (OpenAI, Groq, Ollama all speak this API) |
| Vector store | In-memory, brute-force cosine | 33 chunks → instant; behind its own class so pgvector/Chroma can replace it |
| Token counting | jtokkit (cl100k_base) | Count *before* the call to enforce limits; billed tokens come from the provider's `usage` |
| Rate limiting | Bucket4j | Standard token-bucket implementation |
| Tests | JUnit 5, Spring Boot Test, MockMvc, AssertJ | Offline fake LLM + fake embeddings |
| UI | Static HTML + vanilla JS served by Spring Boot | No build step; UI is not the focus |

## Architecture

```mermaid
flowchart TD
    U[User / UI] -->|POST /api/chat<br/>X-User-Id| RL[RateLimitFilter<br/>Bucket4j 10/min]
    RL -->|over limit| R429a[429 RATE_LIMIT_EXCEEDED]
    RL --> C[ChatController<br/>@Valid input]
    C --> S[ChatService]
    S --> B1{BudgetService<br/>daily tokens / cost}
    B1 -->|exceeded| R429b[429 DAILY_BUDGET_EXCEEDED<br/>+ recorded]
    B1 --> Q[Query cleanup<br/>+ follow-up merge]
    Q --> V[Retriever<br/>embed + cosine top-K<br/>threshold 0.65]
    KB[(Knowledge base<br/>7 policy files<br/>33 chunks)] -.startup: load, chunk, embed.-> VS[(In-memory<br/>vector store)]
    V <--> VS
    V --> F[ContextFilter<br/>dedup + max 5 chunks]
    F -->|no relevant chunk| NF[Not found<br/>NO LLM CALL]
    F --> H[HistoryManager<br/>last 5 exchanges + summary<br/>≤ 1200 tokens]
    H --> PB[PromptBudgeter<br/>≤ 4000 input tokens]
    PB --> B2{BudgetService<br/>with estimate}
    B2 --> L[LLM Gemini<br/>max 500 output tokens]
    L --> AP[AnswerParser<br/>validate SOURCES]
    AP --> UT[UsageTracker<br/>tokens + cost]
    NF --> UT
    UT --> OUT[answer + sources + usage]
```

<details><summary>Plain-text version</summary>

```
[User] → RateLimitFilter (429) → ChatController (validation) → ChatService
   → BudgetService pre-check (429 + recorded)
   → Query cleanup → Retriever (embed, cosine top-K, threshold) ⇄ Vector store ← Knowledge base
   → ContextFilter (dedup, max chunks) ── nothing relevant → "not found" (no LLM call)
   → HistoryManager (window + summary, history token cap)
   → PromptBudgeter (max input tokens) → BudgetService (with estimate)
   → LLM (max output tokens) → AnswerParser (validated sources)
   → UsageTracker (tokens + cost) → answer + sources + usage
```
</details>

## Setup & run

**Requirements:** Java 17+, Maven 3.9+ (or IntelliJ IDEA, which bundles Maven), a Gemini API key from
<https://aistudio.google.com/apikey> (free tier is enough).

```bash
# 1. Set the API key (never commit it)
#    Windows (Command Prompt) — then restart the terminal / IDE:
setx GEMINI_API_KEY "your-key-here"
#    macOS / Linux:
export GEMINI_API_KEY="your-key-here"

# 2. Run the tests (offline, no key needed)
mvn test

# 3. Start the app
mvn spring-boot:run
```

On startup the log shows:
`Knowledge base ingested: 7 documents, 33 chunks, ~754 tokens, embedding dimension 3072`

- Chat UI: <http://localhost:8081/>
- Health: <http://localhost:8081/api/health>

Logs are also written to `logs/app.log` (git-ignored).

**Run without a key:** set `ai.provider: fake` to use the offline stub (keyword embeddings, echo answers).

## Configuration

All limits, models and prices live in `src/main/resources/application.yml`; an annotated copy is in
[`application-example.yml`](application-example.yml). Values are bound to a validated
`@ConfigurationProperties` record (`AiProperties`), so an invalid value stops the app at startup.

```yaml
ai:
  max-input-tokens: 4000
  max-output-tokens: 500
  max-context-chunks: 5
  max-history-tokens: 1200
  top-k: 8
  similarity-threshold: 0.65
  history-window: 5
  pricing:
    input-cost-per-1k-tokens: 0.0003
    output-cost-per-1k-tokens: 0.0025
  budget:
    max-daily-tokens-per-user: 10000
    max-daily-cost-per-user: 0.10
rate-limit:
  requests-per-minute: 10
```

> Pricing is deliberately not hard-coded. The values above are example paid-tier list prices used for
> the cost estimates in this README; update them from <https://ai.google.dev/pricing> for the model you use.

## API

The caller is identified by the optional `X-User-Id` header (falls back to the client IP). Rate limits,
budgets and conversation ownership are per caller.

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/chat` | Ask a question (omit `conversationId` to start a new conversation) |
| `POST` | `/api/conversations` | Create an empty conversation |
| `GET` | `/api/conversations/{id}` | Conversation history |
| `DELETE` | `/api/conversations/{id}` | Clear (delete) a conversation |
| `GET` | `/api/usage` | Token / cost usage and limits |
| `GET` | `/api/rag/search?q=...&topK=10` | Retrieval scores only (no LLM call) — used to tune the threshold |
| `GET` | `/api/rag/stats` | Chunk count and sources |
| `POST` | `/api/experiment/run?delayMs=5000&modes=both&limit=0` | Baseline vs. optimized experiment |
| `GET` | `/api/health` | Status and configuration (never the key) |

### `POST /api/chat`

```bash
curl -X POST http://localhost:8081/api/chat \
  -H "Content-Type: application/json" -H "X-User-Id: alice" \
  -d '{"message":"How many annual leave days do I get?"}'
```
PowerShell:
```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/chat -ContentType "application/json" `
  -Headers @{"X-User-Id"="alice"} -Body '{"message":"How many annual leave days do I get?"}' | ConvertTo-Json -Depth 5
```
Response:
```json
{
  "conversationId": "54c8608c-4555-4078-874b-72f22c729e89",
  "answer": "Eligible employees receive 24 working days of annual leave per calendar year.",
  "sources": ["Leave_Policy.txt"],
  "usage": {
    "inputTokens": 227,
    "outputTokens": 24,
    "totalTokens": 251,
    "estimatedCost": 0.0001281,
    "breakdown": {
      "mode": "optimized",
      "systemPromptTokens": 96,
      "contextTokens": 101,
      "historyTokens": 0,
      "questionTokens": 9,
      "chunksRetrieved": 3,
      "chunksSentToLlm": 3,
      "duplicatesRemoved": 0,
      "chunksTrimmedForTokenLimit": 0,
      "historyMessagesSent": 0,
      "historyMessagesOmitted": 0,
      "summaryUsed": false,
      "llmCalled": true
    }
  }
}
```
Follow-up in the same conversation: send the returned `conversationId` with the next message.

### Error responses

| Status | `error` | When |
|---|---|---|
| 400 | `Invalid request` | Blank message, > 1000 chars, invalid `conversationId` |
| 404 | `Conversation not found` | Unknown id, or a conversation owned by another user |
| 429 | `RATE_LIMIT_EXCEEDED` | More than N requests/minute (includes `Retry-After` header) |
| 429 | `DAILY_BUDGET_EXCEEDED` | Daily token or cost budget reached (`limitType`: `TOKENS`/`COST`, `used`, `limit`, `resetsAt`) |
| 502 | `The AI provider request failed...` | Provider error after retries (details only in server logs) |

```json
{ "error": "DAILY_BUDGET_EXCEEDED", "limitType": "TOKENS",
  "message": "Your daily AI budget has been reached: 10000 of 10000 tokens used today. The budget resets at midnight.",
  "used": 10000, "limit": 10000, "resetsAt": "2026-12-19T00:00+05:30[Asia/Calcutta]" }
```

### `GET /api/usage` (abridged, example values)
```json
{
  "requests": 42, "inputTokens": 18450, "outputTokens": 5210, "totalTokens": 23660, "estimatedCost": 0.084,
  "llmCalls": 39, "answeredWithoutLlm": 3, "blockedRequests": 2,
  "inputTokenBreakdown": { "systemPromptTokens": 3744, "contextTokens": 6120, "historyTokens": 7830,
                           "questionTokens": 410, "duplicateChunksRemoved": 5, "historyMessagesOmitted": 64 },
  "averagePerLlmCall": { "inputTokens": 473.1, "outputTokens": 133.6, "totalTokens": 606.7, "estimatedCost": 0.00215 },
  "currentUser": { "userId": "user:alice", "today": { ... }, "remainingTokens": 7310, "remainingCost": 0.091 },
  "limits": { "maxInputTokens": 4000, "maxOutputTokens": 500, "maxDailyTokensPerUser": 10000, "requestsPerMinute": 10, ... },
  "perUserToday": { "user:alice": { ... } },
  "recentBlocked": [ { "at": "...", "userId": "user:bob", "reason": "RATE_LIMIT" } ]
}
```

## How each requirement is implemented

Paths are under `src/main/java/com/copart/chatbot/`.

### 1. Chatbot
- `controller/ChatController` → `service/ChatService.chat(...)` orchestrates one turn.
- `controller/ConversationController` — new / history / clear.
- Every response carries `answer`, `sources`, and `usage` (`dto/ChatResponse`, `dto/Usage`).

### 2. RAG pipeline
| Step | Class | Notes |
|---|---|---|
| Load | `rag/DocumentLoader` | All `.txt` in `ai.knowledge-base-location` |
| Chunk | `rag/Chunker` | One fact per line, prefixed with the document title (*"Employee Leave Policy - Annual Leave: …"*). Boilerplate lines (`Purpose:`, `Important: …fictional`) skipped. Lines > 200 tokens split at sentence boundaries. Result: 33 chunks, ~754 tokens |
| Embed + store | `rag/IngestionService`, `rag/InMemoryVectorStore` | At startup, batched; fails fast on a bad key/model |
| Retrieve | `rag/Retriever` | Query cleanup → embed → cosine → top-K (`ai.top-k`) → threshold (`ai.similarity-threshold`) |
| Filter | `rag/ContextFilter` | Removes near-duplicates (cosine ≥ 0.95 or identical text), keeps at most `max-context-chunks` |
| Prompt | `service/PromptBuilder` | Grounding rules + numbered excerpts with source file names |
| Answer | `service/AnswerParser` | Splits the `SOURCES:` line; keeps only files that were in the context |

**Hallucination control (two layers):** (1) if no chunk passes the threshold the service returns
*"I could not find that information in the available knowledge base."* without calling the LLM;
(2) the prompt forbids outside knowledge and requires that exact sentence when the excerpts don't contain the answer.

**Threshold tuning:** `GET /api/rag/search` showed supported questions score **0.75–0.86** against their best chunk and
unsupported ones (CEO salary, revenue, headcount) **0.52–0.61**, so the threshold is set to **0.65**.

### 3. Conversation memory — `memory/`
- `ConversationStore` keeps the full history per conversation, owned by the creating user.
- `HistoryManager` builds what the LLM sees: the last `history-window` (5) exchanges verbatim + an
  **extractive summary** of older turns (*"Earlier in this conversation the user asked about: q1; q2; …"*),
  then trims oldest-first until it fits `max-history-tokens`.
- Short follow-ups (≤ 6 words, e.g. *"and sick leave?"*) are retrieved together with the previous user question.

### 4. Token optimization
- `token/TokenCounter` (jtokkit) estimates tokens before the call.
- `service/PromptBudgeter` guarantees `max-input-tokens`: drops oldest history → summary → lowest-ranked chunks (always keeps the best chunk).
- `llm/OpenAiCompatibleClient` sends `max_tokens = max-output-tokens` and `reasoning_effort` (limits billed "thinking" tokens).
- Tracked per request (`dto/Usage.Breakdown`): system-prompt, context, history, question, input, output, total tokens, cost, chunks retrieved/sent/trimmed, duplicates removed, history sent/omitted, summary used, LLM called.

### 5. LLM cost / price limits — `cost/`
- `CostCalculator`: `input/1000 × input-price + output/1000 × output-price` (BigDecimal), prices from config.
- `BudgetService`: per-user daily `max-daily-tokens-per-user` and `max-daily-cost-per-user`, checked **twice** —
  before retrieval (already over → don't spend even an embedding call) and before the LLM call (would this request's
  estimated input cross the limit?). When exceeded: no LLM call, HTTP 429 `DAILY_BUDGET_EXCEEDED` with a clear message,
  and the block is recorded (`UsageTracker.recordBlocked`, visible in `/api/usage`).

### 6. Rate limiting — `ratelimit/RateLimitFilter`
- Servlet filter (runs before controllers, so rejected requests cost nothing), one Bucket4j bucket per caller,
  `requests-per-minute` capacity with greedy refill → HTTP 429 + `Retry-After`.
- Independent from the budget: different class, configuration, and error code.

### 7. Usage API — `usage/UsageTracker`, `usage/UsageStats`, `controller/UsageController`

### 8. Prompt optimization pipeline
Question → `Retriever.cleanQuery` → vector search → top-K → `ContextFilter` (dedup/irrelevant) →
`PromptBudgeter` (context-token budget) → `HistoryManager` (controlled history) → LLM.

### 9. Security — see [Security](#security). 10. Testing — see [Testing](#testing).

## Token / cost optimization experiment

`ExperimentService` asks the **20 validation questions** (`RAG_Validation_Questions.txt`) as **one multi-turn
conversation**, once per mode, against the real Gemini API, and records the metrics. Full per-question results:
[`docs/experiment-results.json`](docs/experiment-results.json).

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8081/api/experiment/run?delayMs=5000" -TimeoutSec 1800 | ConvertTo-Json -Depth 3
```

| Setting | Baseline | Optimized |
|---|---|---|
| Chunks sent | top 10, no threshold, no dedup | top 8 → threshold 0.65 → dedup → max 5 |
| History | full conversation | last 5 exchanges + summary, ≤ 1200 tokens |
| Input limit | none | 4000 tokens |
| Output limit | 1000 | 500 |
| Thinking | provider default | `minimal` |
| No relevant chunk | LLM still called | answered without LLM |

### Results (gemini-3.5-flash-lite, 20 questions)

| Metric (average per request) | Baseline | Optimized | Reduction |
|---|---:|---:|---:|
| Input tokens | 783.7 | 373.7 | **52.3%** |
| – of which retrieved context | 348.7 | 101.1 | 71.0% |
| – of which conversation history | 339.6 | 180.2 | 46.9% |
| Output tokens | 25.8 | 25.2 | 2.3% |
| **Total tokens** | 809.4 | 398.9 | **50.7%** |
| **Estimated cost / request** | $0.000299 | $0.000175 | **41.6%** |
| Total cost (20 requests) | $0.00599 | $0.00350 | 41.6% |
| LLM calls | 20 | 18 | 2 answered for free |
| Unsupported questions refused | 3 / 3 | 3 / 3 | |
| Supported questions answered | 16 / 17 | 16 / 17 | |

### What the results show
- **Context:** baseline sends ~10 chunks (~350 tokens) for every question; optimized sends only relevant,
  de-duplicated chunks (~100 tokens) — a **71%** reduction with no loss of correct answers.
- **History:** baseline history grows linearly with the conversation (0 → 658 tokens by question 20);
  optimized history levels off around **250–290 tokens** once the 5-exchange window is full. The longer the
  conversation, the larger the saving.
- **Not-found short-circuit:** 2 of the 3 unsupported questions scored below the threshold and cost **0 LLM tokens**.
  (The third, *"What is the CEO's salary?"*, is short, so it was merged with the previous question for retrieval;
  the LLM still correctly refused.)
- **Output tokens are already small** (~25) because answers are 1–3 sentences, so cost falls less than tokens
  (output tokens are ~8× more expensive per token than input).

### Finding: hidden "thinking" tokens dominated output cost
A first experiment run used `reasoning_effort: low`. Visible answers were ~25 tokens, but the provider billed
**~290 output tokens per answer** — hidden reasoning tokens, ~90% of output and the largest cost driver.
Switching to minimal/default thinking cut average output from **295 → 26 tokens** and baseline cost per request
from **$0.00097 → $0.00030 (−69%)**, with identical answers. This is why output tokens are measured as
`total_tokens − prompt_tokens` rather than only `completion_tokens`.

### Trade-offs observed
- **Lighter context can cost an answer:** each mode wrongly refused one supported question (baseline:
  *"confidential information in external AI"*; optimized: *"Does IT ever ask for a password?"*). With a
  flash-lite model and minimal thinking, the model occasionally over-applies the "not found" rule; a stronger
  model or slightly more context (e.g. `max-context-chunks: 6`) trades tokens for that last answer.
- **Summary loses detail:** older answers are reduced to the topics of earlier questions, so a question that
  depends on a specific answer from > 5 exchanges ago may need to be re-asked.
- **Threshold is a precision/recall dial:** 0.65 separates the measured groups cleanly; too high would refuse
  valid paraphrased questions, too low would call the LLM for unsupported ones.

## Design decisions & trade-offs

| Decision | Reason | Trade-off |
|---|---|---|
| Own thin client for the OpenAI-compatible API instead of a framework (e.g. Spring AI) | Exact control of `max_tokens`, `reasoning_effort` and `usage` parsing; easy to explain; provider swap by config | A little more code (retries, parsing) |
| Flash-Lite model | Short grounded answers don't need a large model; 15 RPM / 500 RPD free tier | Slightly more prone to over-refusal than Flash |
| Line-level chunking with title prefix | Policy files are one fact per line; self-contained chunks retrieve precisely | Long prose documents fall back to sentence splitting |
| In-memory vector store | 33 chunks; zero infrastructure | Not shared across instances; re-embeds on restart |
| Threshold + "not found" short-circuit | Strongest anti-hallucination and zero-cost path for unsupported questions | Must be tuned per embedding model |
| Embedding-based dedup | Catches paraphrased duplicates (Travel vs. Expense 10-day rule), not just identical text | Needs a second threshold |
| Extractive history summary (no LLM call) | Free, deterministic, no extra latency | Keeps question topics, not earlier answers |
| Trim order: history → summary → chunks | The current question's evidence is most valuable; old chat least | Very long conversations lose early context first |
| Budget checked twice, before retrieval and before the LLM | Avoid spending even embedding calls when already over; block requests that would cross the limit | Output can exceed by at most `max-output-tokens` (which is capped) |
| Rate limit as a servlet filter | Rejected requests never reach business logic | In-memory buckets are per instance |
| 429 for both rate limit and budget, distinct `error` codes | Both mean "try later"; clients can tell them apart | — |
| Fake LLM / embeddings for tests | Tests are offline, free and deterministic; the fake counts calls to prove the real LLM was *not* called | Fake retrieval quality ≠ real |
| Retries (3×, backoff) on 429/5xx/invalid body | Free-tier providers return transient 503/429 | Slower failure in a real outage |

## Testing

```bash
mvn test        # 36 tests, all offline (ai.provider=fake via the "test" profile)
```

| Required test | Test class / method |
|---|---|
| RAG retrieval | `rag/RagRetrievalTest` — right document is top-ranked for leave, hotel, IT ticket, WFH; 7 docs ingested; no boilerplate |
| Known answer | `service/ChatServiceTest.knownAnswerIsGroundedWithSourceAndUsage` — answer contains "24", source `Leave_Policy.txt` |
| Unsupported / hallucination | `service/ChatServiceTest.unsupportedQuestionReturnsNotFoundWithoutCallingTheLlm` — exact not-found text, no sources, **LLM call count unchanged** |
| Rate limit | `ratelimit/RateLimitTest` — 4th request → 429 + `Retry-After`; separate buckets per user; health not limited |
| Token limit | `service/PromptBudgeterTest` (never exceeds limit, trim order, best chunk kept), `memory/HistoryTokenLimitTest` |
| Cost budget | `cost/BudgetTest` — token and cost limits → 429, LLM not called, block recorded; under-budget user served |
| Conversation memory | `memory/ConversationMemoryTest` — 8 turns stored, ≤ 10 history messages sent, summary present, per-user isolation |
| Controller / service | `controller/ChatControllerTest` (validation 400s), `controller/ConversationAndUsageControllerTest` (new → ask → history → clear, 404 for other users, usage endpoint), `ChunkerTest`, `ContextFilterTest`, `AnswerParserTest`, `ChatbotApplicationTests` |

The real-provider behaviour is covered by the experiment run above (20 questions × 2 modes).

## Security

- **Secrets:** the API key comes only from the `GEMINI_API_KEY` environment variable; nothing secret is in the repo.
  `.gitignore` excludes `.env`, local config files, IDE settings, `target/` and `logs/`.
- **Input validation:** message required, ≤ 1000 characters; `conversationId` and `X-User-Id` restricted to safe characters.
- **No sensitive logging:** prompts and keys are never logged; provider errors are logged as status + truncated message;
  clients receive generic error messages.
- **Isolation:** conversations are visible only to the user who created them (others get 404, no existence leak).
- **CORS:** only the configured origin (`app.cors.allowed-origins`) may call `/api/**` from a browser.
- **Identity:** `X-Forwarded-For` is deliberately not trusted (spoofable). `X-User-Id` is a demo stand-in — in production
  the user would come from authentication (e.g. Spring Security + JWT), which also makes per-user limits tamper-proof.
- **Experiment endpoint** bypasses the per-user budget and is controlled by `ai.experiment-enabled` (disable in production).

## Limitations & next steps
- State (conversations, usage, rate-limit buckets) is in memory: lost on restart and per instance → Redis / database.
- Vector store is brute-force in memory → pgvector / Chroma for larger knowledge bases; re-ingest on document change.
- Pre-call token counts use the cl100k tokenizer (an estimate for Gemini); billing uses the provider's reported usage.
- Follow-up detection is a word-count heuristic; a cue-word check or LLM query rewriting would avoid merging short
  standalone questions (seen with *"What is the CEO's salary?"*).
- Optional LLM-generated summaries would preserve older answers at the cost of an extra call.
- Real authentication instead of the `X-User-Id` header.

## Project structure
```
src/main/java/com/copart/chatbot
├── config/       AiProperties, RateLimitProperties, WebConfig (CORS, Clock)
├── controller/   Chat, Conversation, Usage, RagDebug, Experiment, Health
├── cost/         CostCalculator, BudgetService
├── dto/          ChatRequest, ChatResponse, Usage
├── exception/    GlobalExceptionHandler, BudgetExceededException, ConversationNotFoundException
├── llm/          LlmClient, EmbeddingClient, OpenAiCompatibleClient, FakeLlmClient, FakeEmbeddingClient
├── memory/       Conversation, ConversationStore, HistoryManager
├── rag/          DocumentLoader, Chunker, IngestionService, InMemoryVectorStore, Retriever, ContextFilter
├── ratelimit/    RateLimitFilter
├── service/      ChatService, PromptBuilder, PromptBudgeter, AnswerParser, ExperimentService
├── token/        TokenCounter
└── usage/        UsageTracker, UsageStats, UserIdResolver
src/main/resources
├── application.yml
├── knowledge-base/   the 7 policy documents
├── experiment/       RAG_Validation_Questions.txt
└── static/index.html chat UI
src/test/...          36 tests
docs/
├── assignment/              original brief and supplied files
└── experiment-results.json  full experiment output
application-example.yml      annotated configuration example
```
