# Central de Incidentes

## Correlação

O RAG de soluções continua usando `ticket_solution_embeddings`, exclusivo para tickets resolvidos. A Central usa a tabela separada `ticket_active_embeddings`; ao encerrar um ticket, sua entrada ativa é removida e o fluxo de solução existente continua responsável pelo embedding resolvido.

Uma sugestão é criada somente quando há, por padrão, pelo menos 3 tickets ativos do mesmo tenant e serviço, abertos na janela de 24 horas e com similaridade cosseno mínima de 0,80. Esses valores são configuráveis por `INCIDENT_MINIMUM_TICKETS`, `INCIDENT_WINDOW_HOURS`, `INCIDENT_MIN_SIMILARITY`, `INCIDENT_MAX_CANDIDATES` e `INCIDENT_REQUIRE_SAME_SERVICE`. Similaridade é um sinal vetorial, não uma probabilidade.

Eventos são processados de forma assíncrona pela fila `ticket.incident.correlation`. Hash de conteúdo evita regeneração desnecessária; constraints e um advisory lock transacional por tenant dão idempotência e serializam decisões concorrentes sem bloquear organizações diferentes. Falhas transitórias têm retry e seguem para `ticket.incident.correlation.dlq`. A criação/edição do ticket não depende do Ollama.

Associações automáticas atualizam apenas sugestões (`SUGGESTED`). Um incidente já confirmado ou em investigação nunca recebe tickets automaticamente. Confirmação, rejeição, severidade, status e vínculos manuais são auditados.

## Tempo real

`GET /api/v1/incidents/stream` usa SSE autenticado. O frontend abre o stream com `fetch` e header Bearer, portanto o JWT não aparece na URL. Os emitters são separados por tenant. Em implantação com múltiplas réplicas, o fan-out em memória deve ser substituído por Redis ou pelo RabbitMQ para propagar eventos entre instâncias.

## Demonstração

Com API, RabbitMQ, PostgreSQL/pgvector e Ollama ativos, configure um serviço com SLA HIGH e execute:

```bash
OPSPILOT_TOKEN=<jwt> OPSPILOT_SERVICE_ID=<uuid> ./scripts/demo-incidents.sh
```

O script cria três relatos de falha de pagamento e um ticket de impressora não relacionado. Os dados passam pela API e pelo processamento assíncrono reais; não há mock de resposta.
