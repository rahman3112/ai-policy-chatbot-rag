# AI Policy Chatbot (RAG + Token/Cost Controls)

Spring Boot chatbot that answers questions from fictional company policy documents using
Retrieval-Augmented Generation, with conversation memory, rate limiting, and token/cost budgets.

> Work in progress — built for the Copart intern assignment (see `docs/assignment/`).

## Requirements
- Java 17+
- Maven 3.9+ (or IntelliJ IDEA, which bundles Maven)
- A Gemini API key from https://aistudio.google.com/apikey (free tier is enough)

## Setup
```bash
# Windows (Command Prompt) - then restart the terminal/IDE
setx GEMINI_API_KEY "your-key-here"

# macOS / Linux
export GEMINI_API_KEY="your-key-here"
```

## Run
```bash
mvn spring-boot:run
curl http://localhost:8081/api/health
```

## Try it
```bash
# Ask a question (omit conversationId to start a new conversation)
curl -X POST http://localhost:8081/api/chat -H "Content-Type: application/json" \
     -d "{\"message\":\"How many annual leave days do I get?\"}"

# See retrieval scores without calling the LLM (useful to tune similarity-threshold)
curl "http://localhost:8081/api/rag/search?q=annual%20leave"
curl http://localhost:8081/api/rag/stats
```

## Test
```bash
mvn test
```
Tests use `ai.provider=fake`, so they never call the real LLM and need no API key.

## Project layout
```
src/main/java/com/copart/chatbot
  config/       AiProperties, RateLimitProperties (bound from application.yml)
  controller/   REST endpoints
src/main/resources
  application.yml
  knowledge-base/   the 7 policy documents used for RAG
src/test/resources
  RAG_Validation_Questions.txt
docs/assignment/    original assignment brief and supplied files
```
