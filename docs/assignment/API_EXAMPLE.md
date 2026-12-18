# Suggested API

POST /api/chat
GET  /api/conversations/{id}
DELETE /api/conversations/{id}
GET /api/usage

## POST /api/chat
Request:
{
  "conversationId": "abc123",
  "message": "How many annual leave days do I get?"
}

Response:
{
  "conversationId": "abc123",
  "answer": "Eligible employees receive 24 working days...",
  "sources": ["Leave_Policy.txt"],
  "usage": {
    "inputTokens": 850,
    "outputTokens": 120,
    "totalTokens": 970,
    "estimatedCost": 0.0021
  }
}

The exact API shape may be changed if documented clearly.
