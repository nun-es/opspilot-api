# Incident Center

## Correlation

The solutions RAG still uses `ticket_solution_embeddings`, which holds only resolved tickets. The Incident Center uses the separate `ticket_active_embeddings` table; when a ticket is closed, its active entry is removed and the existing solution flow stays responsible for the resolved embedding.

A suggestion is created only when there are, by default, at least 3 active tickets from the same tenant and service, opened within a 24-hour window and with a minimum cosine similarity of 0.80. These values can be configured with `INCIDENT_MINIMUM_TICKETS`, `INCIDENT_WINDOW_HOURS`, `INCIDENT_MIN_SIMILARITY`, `INCIDENT_MAX_CANDIDATES` and `INCIDENT_REQUIRE_SAME_SERVICE`. Similarity is a vector signal, not a probability.

Events are processed asynchronously through the `ticket.incident.correlation` queue. A content hash avoids unnecessary regeneration; constraints and a transactional advisory lock per tenant provide idempotency and serialize concurrent decisions without blocking other organizations. Transient failures are retried and then go to `ticket.incident.correlation.dlq`. Creating or editing a ticket does not depend on Ollama.

Automatic associations only update suggestions (`SUGGESTED`). An incident that is already confirmed or under investigation never receives tickets automatically. Confirmation, rejection, severity, status and manual links are audited.

## Real time

`GET /api/v1/incidents/stream` uses authenticated SSE. The frontend opens the stream with `fetch` and a Bearer header, so the JWT does not appear in the URL. Emitters are separated by tenant. In a deployment with several replicas, the in-memory fan-out must be replaced by Redis or RabbitMQ to propagate events across instances.

## Demo

With the API, RabbitMQ, PostgreSQL/pgvector and Ollama running, set up a service with a HIGH SLA and run:

```bash
OPSPILOT_TOKEN=<jwt> OPSPILOT_SERVICE_ID=<uuid> ./scripts/demo-incidents.sh
```

The script creates three payment failure reports and one unrelated printer ticket. The data goes through the real API and asynchronous processing; no response is mocked.
