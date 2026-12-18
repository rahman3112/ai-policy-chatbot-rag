# Intern Project — AI Knowledge Chatbot with RAG, Rate Limiting & Token/Cost Controls

## Objective
Build a working Java/Spring Boot chatbot that answers questions from the supplied fictional company policy documents.

The important part of this assignment is not only making the chatbot work. The intern must also control retrieval quality, conversation size, token consumption, request rate, and estimated LLM cost.

## Required Stack
- Java 17+
- Spring Boot 3.x
- REST API
- LLM API of choice (OpenAI or an approved equivalent)
- Embedding model
- Vector store such as pgvector, Chroma, FAISS, or another reasonable choice
- Bucket4j, Redis, or an equivalent rate-limiting mechanism
- Simple web UI or a lightweight frontend
- JUnit tests

## Core Features

### 1. Chatbot
Implement:
- New conversation
- Ask questions
- Multi-turn conversation
- Clear conversation
- Conversation history
- Source references in the answer

Example response:
```json
{
  "answer": "Eligible employees receive 24 working days of annual leave per calendar year.",
  "sources": ["Leave_Policy.txt"],
  "usage": {
    "inputTokens": 850,
    "outputTokens": 120,
    "totalTokens": 970,
    "estimatedCost": 0.0021
  }
}
```

### 2. RAG
Build a complete pipeline:
Document loading -> chunking -> embeddings -> vector storage -> retrieval -> context filtering -> prompt construction -> LLM -> answer.

Requirements:
- Chunk the supplied documents.
- Store embeddings.
- Retrieve relevant chunks.
- Return source filenames.
- Do not answer unsupported questions from model knowledge.
- Use a configurable top-K.
- Remove duplicate or highly overlapping chunks before sending them to the LLM.

### 3. Conversation Memory
Do not keep sending the entire conversation forever.

Implement:
- Recent-message window, e.g. last 5 user/assistant exchanges.
- Conversation summary for older messages, or another documented strategy.
- Configurable maximum history tokens.

### 4. Token Optimization
The intern must measure token usage and reduce unnecessary tokens.

Track at least:
- Input tokens
- Retrieved-context tokens
- Conversation-history tokens
- Output tokens
- Total tokens
- Estimated cost

Required controls:
```yaml
ai:
  max-input-tokens: 4000
  max-output-tokens: 500
  max-context-chunks: 5
  max-history-tokens: 1200
```

The application must prevent a request from exceeding configured limits by trimming or reducing context/history.

### 5. LLM Cost / Price Limits
Do not hard-code provider pricing.

Make pricing configurable:
```yaml
ai:
  pricing:
    input-cost-per-1k-tokens: 0.0
    output-cost-per-1k-tokens: 0.0
```

The application should calculate an estimated cost for every request.

Also implement a configurable user budget, for example:
```yaml
ai:
  budget:
    max-daily-tokens-per-user: 10000
    max-daily-cost-per-user: 0.10
```

When the user reaches a configured budget:
- Stop the LLM call.
- Return a clear response explaining that the configured daily AI budget has been reached.
- Record the blocked request.

### 6. Rate Limiting
Example default:
- 10 requests per minute per user/IP.
- Return HTTP 429 when exceeded.

The rate limit and token/cost budget are separate controls.

### 7. Usage API
Implement:
`GET /api/usage`

Example:
```json
{
  "requests": 42,
  "inputTokens": 18450,
  "outputTokens": 5210,
  "totalTokens": 23660,
  "estimatedCost": 0.084
}
```

Include enough information to understand where tokens are being spent.

### 8. Prompt Optimization
Use a pipeline similar to:
Question
-> query cleanup
-> vector search
-> retrieve top K
-> remove duplicate/irrelevant chunks
-> enforce context-token budget
-> combine with controlled conversation history
-> call LLM

Do not simply send all retrieved documents to the model.

### 9. Security
- API keys must come from environment variables/configuration.
- Never commit secrets.
- Validate request input.
- Do not log passwords, API keys, or sensitive prompts unnecessarily.
- Add basic CORS/security controls as appropriate.

### 10. Testing
At minimum:
- RAG retrieval test
- Known-answer test
- Unsupported-question/hallucination test
- Rate-limit test
- Token-limit test
- Cost-budget test
- Conversation-memory test
- Controller/service unit tests

## Required Optimization Experiment
The intern must run the chatbot in two modes:

### Baseline
Send a larger amount of retrieved context and conversation history.

Record:
- Average input tokens
- Average output tokens
- Average total tokens
- Estimated cost/request

### Optimized
Apply:
- Context trimming
- Chunk deduplication
- History window/summarization
- Input/output token limits

Record the same metrics.

The README must explain the result and trade-offs.

## Example Success Criteria
A good implementation should be able to answer:
- "How many annual leave days do I get?"
- "Can I work from home three days every week?"
- "What is the domestic hotel reimbursement limit?"
- "How quickly does IT acknowledge a standard ticket?"

For unsupported questions such as company revenue or CEO salary, the chatbot should not invent an answer.

## Deliverables
1. Complete source code.
2. README with setup/run instructions.
3. Architecture diagram.
4. Configuration example.
5. API examples.
6. Test cases.
7. Token/cost optimization comparison.
8. Short explanation of design decisions.
9. Knowledge-base files supplied with this assignment.

## Evaluation
| Area | Weight |
|---|---:|
| Working chatbot | 15 |
| RAG quality and source grounding | 20 |
| Token optimization | 15 |
| Cost/price controls | 10 |
| Rate limiting | 10 |
| Conversation memory | 10 |
| Java/Spring Boot design | 10 |
| Testing & security | 5 |
| Documentation | 5 |
| Total | 100 |

## Notes
AI coding assistants are allowed. The intern is expected to understand, test, and explain the generated code.

Do not spend the assignment trying to build a production-grade UI. The priority is a working backend, reliable RAG, measurable token optimization, and cost controls.
