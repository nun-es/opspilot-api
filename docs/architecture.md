# OpsPilot API architecture

This document describes the OpsPilot API architecture, from the big picture to the details, following the idea of the [C4 Model](https://c4model.com/). The context and container diagrams are in the [README](../README.md#architecture); this document covers the components, the main flows and the data model.

The names in the diagrams match the code (classes, queues, tables and `docker-compose.yaml` services).

## Contents

- [Legend](#legend)
- [Components](#components)
  - [Domains and layers](#domains-and-layers)
  - [Transactional Outbox](#transactional-outbox)
  - [Queues, consumers and DLQs](#queues-consumers-and-dlqs)
- [Main flows](#main-flows)
  - [Ticket creation and AI analysis with RAG](#ticket-creation-and-ai-analysis-with-rag)
  - [Ticket resolution and solution embedding](#ticket-resolution-and-solution-embedding)
  - [Incident correlation and SSE](#incident-correlation-and-sse)
- [Data model (core)](#data-model-core)

## Legend

All diagrams use the same colors and shapes. Arrows point from the side that starts the communication, and the label names the protocol or mechanism.

```mermaid
flowchart LR
    interno["Internal component"]:::internal
    externo["External system"]:::external
    banco[("Database or storage")]:::db
    fila{{"Broker, exchange or queue"}}:::queue

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

## Components

The project is a single Maven module and a single Spring Boot process. The RabbitMQ and SQS consumers and the scheduled jobs run inside the `opspilot-api` container. The code follows layers: `controller` → `service` → `repository` → `model`. DTOs (`dto`) and MapStruct mappers (`mapper`) sit between controller and service, and `GlobalExceptionHandler` turns domain exceptions into `ProblemDetail`.

### Domains and layers

Each box groups the controllers and services of one domain. Arrows show direct dependencies between domains (Java method calls). Every domain reaches the database through `repository` and reads the tenant and roles from the JWT through `security`; those arrows are drawn once, from the group.

```mermaid
flowchart LR
    messaging["messaging<br/>Outbox, producers,<br/>consumers and recoverers"]:::internal

    subgraph dominios["Domains (controller → service)"]
        direction TB
        identidade["Identity<br/>AuthController, UserController, OrganizationController<br/>AuthService, UserService, UserInvitationService,<br/>ProfileService, OrganizationService"]:::internal
        catalogo["Catalog<br/>TeamController, TeamMemberController,<br/>ManagedServiceController, SlaPolicyController<br/>TeamService, TeamMemberService,<br/>ManagedServiceService, SlaPolicyService"]:::internal
        tickets["Tickets<br/>TicketController, TicketAttachmentController, FeaturesController<br/>TicketService, TicketCommentService,<br/>TicketHistoryService, TicketAttachmentService"]:::internal
        ia["Ticket AI (RAG)<br/>TicketAiController<br/>TicketAiService, TicketSimilarityService,<br/>TicketSolutionEmbeddingService, TicketAiAnalysisPersistenceService"]:::internal
        incidentes["Incidents<br/>IncidentController<br/>IncidentService, IncidentCorrelationService,<br/>IncidentContainmentCopilotService,<br/>IncidentContainmentPriorityService, IncidentRealtimeService"]:::internal
        sla["SLA<br/>TicketSlaAlertController, SlaMonitoringScheduler<br/>SlaMonitoringService, SlaAlertProcessingService,<br/>SlaAlertFailureService, TicketSlaAlertService"]:::internal
        dashboard["Dashboard<br/>DashboardController, DashboardService"]:::internal
    end

    subgraph infra["Infrastructure"]
        direction TB
        security["security<br/>SecurityConfig, JwtService, CurrentUser,<br/>TicketAuthorizationPolicy"]:::internal
        aiPkg["ai<br/>AiProvider → OllamaAiProvider,<br/>OllamaEmbeddingProvider,<br/>OllamaIncidentContainmentProvider"]:::internal
        storage["storage/s3<br/>S3StorageService"]:::internal
        mail["mail<br/>EmailService"]:::internal
        repository[("repository + model<br/>Spring Data JPA")]:::db
    end

    tickets -->|"ApplicationEvent"| messaging
    identidade -->|"OutboxEventRepository.save"| messaging
    messaging -->|"consumers"| ia
    messaging -->|"consumers"| incidentes
    messaging -->|"consumers"| sla
    messaging -->|"UserInvitationConsumer"| mail
    ia -->|"acceptSuggestion"| tickets
    incidentes -->|"TicketSimilarityService"| ia
    ia --> aiPkg
    incidentes --> aiPkg
    tickets -->|"presigned URL"| storage
    sla --> mail
    dominios -->|"JWT, TicketAuthorizationPolicy"| security
    dominios -->|"Java call"| repository

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- **Identity:** login, account activation by invitation, profile and organization (tenant) creation.
- **Catalog:** teams, members, managed services and SLA policies.
- **Tickets:** ticket lifecycle, comments, history and attachments. All authorization goes through `TicketAuthorizationPolicy`. `FeaturesController` reports whether attachments (S3) are enabled.
- **Ticket AI (RAG):** suggests priority, type and team based on similar resolved tickets. The agent accepts or rejects the suggestion.
- **Incidents:** groups similar active tickets into suggested incidents, generates containment recommendations and notifies clients through SSE.
- **SLA:** detects missed deadlines and sends alerts by e-mail.
- **Dashboard:** aggregated queries per tenant.

### Transactional Outbox

Every event sent to the broker is first stored in the database, in the same transaction as the change that produced it. A job publishes the pending events later. SLA alerts follow the same idea with their own `ticket_sla_alerts` table.

```mermaid
flowchart LR
    subgraph gravacao["Write (same transaction as the change)"]
        ticketService["TicketService"]:::internal
        listener["OutboxEventListener<br/>BEFORE_COMMIT"]:::internal
        userService["UserService"]:::internal
    end

    outbox[("outbox_events")]:::db

    subgraph publicacao["Publishing (scheduled)"]
        scheduler["OutboxPublisherScheduler"]:::internal
        publisher["OutboxPublisher<br/>retry with backoff"]:::internal
        cleanup["OutboxCleanup"]:::internal
        rabbitPublisher["RabbitOutboxEventPublisher"]:::internal
        sqsProducer["SqsTicketCreatedProducer"]:::internal
    end

    exchange{{"opspilot.events"}}:::queue
    sqs{{"Amazon SQS"}}:::queue

    subgraph slaOutbox["SLA alerts"]
        slaScheduler["SlaMonitoringScheduler"]:::internal
        slaAlerts[("ticket_sla_alerts")]:::db
        slaPublisher["SlaAlertPublisher"]:::internal
    end

    ticketService -->|"ApplicationEvent"| listener
    listener -->|"JDBC INSERT"| outbox
    userService -->|"JDBC INSERT (invitation)"| outbox
    scheduler -->|"every 1s"| publisher
    scheduler -->|"every 1h"| cleanup
    publisher -->|"JDBC FOR UPDATE SKIP LOCKED"| outbox
    cleanup -->|"JDBC DELETE old published events"| outbox
    publisher -->|"destination = RABBITMQ"| rabbitPublisher
    publisher -->|"destination = SQS"| sqsProducer
    rabbitPublisher -->|"AMQP + publisher confirm"| exchange
    sqsProducer -->|"SQS SendMessage"| sqs
    slaScheduler -->|"SlaMonitoringService: JDBC INSERT"| slaAlerts
    slaPublisher -->|"JDBC FOR UPDATE SKIP LOCKED"| slaAlerts
    slaPublisher -->|"AMQP + publisher confirm"| exchange

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- `TicketService` publishes `TicketCreatedEvent`, `TicketResolvedEvent` and `TicketCorrelationRequestedEvent` as Spring events. `OutboxEventListener` stores each one in `outbox_events` before the commit.
- `UserService` stores the invitation (`user.invited`) directly through `OutboxEventRepository`.
- Each event keeps its destination. Only `TicketCreated` can go to SQS (`OPSPILOT_TICKET_CREATED_PROVIDER=sqs`); the others always go to RabbitMQ.
- Delivery is at least once: the event id goes as the `messageId` (RabbitMQ) or the `eventId` attribute (SQS), and the consumers are idempotent.

### Queues, consumers and DLQs

Every RabbitMQ queue receives messages from the `opspilot.events` direct exchange. Each queue box also shows the routing key and the DLQ.

```mermaid
flowchart LR
    exchange{{"opspilot.events<br/>(direct)"}}:::queue

    qAi{{"ticket.ai.analysis<br/>key: ticket.created<br/>DLQ: ticket.ai.analysis.dlq"}}:::queue
    qEmbedding{{"ticket.solution.embedding<br/>key: ticket.resolved<br/>DLQ: ticket.solution.embedding.dlq"}}:::queue
    qCorrelation{{"ticket.incident.correlation<br/>key: ticket.correlation.requested<br/>DLQ: ticket.incident.correlation.dlq"}}:::queue
    qSla{{"sla.alert.notification<br/>key: sla.alert.created<br/>DLQ: sla.alert.notification.dlq"}}:::queue
    qInvite{{"user.invitation.email<br/>key: user.invited<br/>DLQ: user.invitation.email.dlq"}}:::queue

    sqs{{"Amazon SQS<br/>TicketCreated"}}:::queue
    sqsDlq{{"Amazon SQS DLQ<br/>RedrivePolicy"}}:::queue

    cAi["TicketCreatedConsumer<br/>→ TicketAiService"]:::internal
    cEmbedding["TicketResolvedConsumer<br/>→ TicketSolutionEmbeddingService"]:::internal
    cCorrelation["TicketCorrelationConsumer<br/>→ IncidentCorrelationService"]:::internal
    cSla["SlaAlertConsumer<br/>→ SlaAlertProcessingService"]:::internal
    cInvite["UserInvitationConsumer<br/>→ EmailService"]:::internal
    cSqs["SqsTicketCreatedConsumer<br/>→ SqsTicketCreatedMessageHandler<br/>→ TicketAiService"]:::internal

    exchange -->|"AMQP"| qAi
    exchange -->|"AMQP"| qEmbedding
    exchange -->|"AMQP"| qCorrelation
    exchange -->|"AMQP"| qSla
    exchange -->|"AMQP"| qInvite

    qAi -->|"AMQP"| cAi
    qEmbedding -->|"AMQP"| cEmbedding
    qCorrelation -->|"AMQP"| cCorrelation
    qSla -->|"AMQP"| cSla
    qInvite -->|"AMQP"| cInvite
    sqs -->|"SQS ReceiveMessage"| cSqs
    sqs -->|"maxReceiveCount"| sqsDlq

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- **RabbitMQ:** each consumer makes 3 attempts with exponential backoff. Permanent failures, such as invalid SMTP credentials for e-mails, are not retried. When the attempts run out, or on a permanent failure, a `MessageRecoverer` republishes the message to the DLQ. For AI analysis and SLA alerts, the recoverers (`TicketAiDeadLetterRecoverer`, `SlaAlertDeadLetterRecoverer`) also mark the record as `FAILED` before republishing.
- **SQS:** the message is deleted only after success. On failure, it returns to the queue when the visibility timeout expires. After `maxReceiveCount` receives, AWS itself moves the message to the DLQ. The application does not create the DLQ; it only validates the `RedrivePolicy` at startup.

## Main flows

### Ticket creation and AI analysis with RAG

The ticket and the event are stored together. The analysis runs later, asynchronously. Ollama calls happen outside database transactions.

```mermaid
sequenceDiagram
    autonumber
    actor frontend as opspilot-front (React + Vite)
    participant controller as TicketController
    participant ticketService as TicketService
    participant listener as OutboxEventListener
    participant postgres as postgres
    participant publisher as OutboxPublisher
    participant rabbitmq as rabbitmq
    participant consumer as TicketCreatedConsumer
    participant aiService as TicketAiService
    participant similarity as TicketSimilarityService
    participant ollama as ollama
    participant recoverer as TicketAiDeadLetterRecoverer

    frontend->>controller: POST /api/v1/tickets (HTTP/REST + JWT)
    controller->>ticketService: create
    ticketService->>postgres: INSERT tickets, ticket_history (JDBC)
    ticketService->>listener: TicketCreatedEvent (ApplicationEvent)
    listener->>postgres: INSERT outbox_events (BEFORE_COMMIT)
    Note over ticketService,postgres: COMMIT: ticket and event in the same transaction
    controller-->>frontend: 201 Created

    loop OutboxPublisherScheduler, every 1s
        publisher->>postgres: lockPendingForPublication (FOR UPDATE SKIP LOCKED)
        publisher->>rabbitmq: ticket.created via RabbitOutboxEventPublisher (AMQP + confirm)
        publisher->>postgres: markPublished, or markFailed with backoff
    end
    Note over publisher,rabbitmq: With the SQS provider, SqsTicketCreatedProducer sends to Amazon SQS<br/>and SqsTicketCreatedConsumer calls the same TicketAiService.

    rabbitmq->>consumer: ticket.ai.analysis (AMQP)
    consumer->>aiService: analyze(ticketId, tenantId)
    aiService->>postgres: prepare: reserves the analysis (lease)
    aiService->>similarity: findSimilarTickets
    similarity->>ollama: POST /api/embed (HTTP)
    similarity->>postgres: similarity search in ticket_solution_embeddings (pgvector)
    aiService->>ollama: POST /api/generate with the similar tickets (HTTP)
    aiService->>postgres: complete: stores ticket_ai_analyses

    opt failure after 3 attempts, or permanent failure
        consumer->>recoverer: recover
        recoverer->>postgres: markFailed
        recoverer->>rabbitmq: republishes to ticket.ai.analysis.dlq (AMQP + confirm)
    end
```

- The same creation transaction also stores a `TicketCorrelationRequestedEvent`, which starts the [correlation flow](#incident-correlation-and-sse).
- Transient failures are retried with backoff (1s, 2s, up to 5s). `AiProviderPermanentException` and `TicketNotFoundException` go straight to the recoverer.
- The lease in `ticket_ai_analyses` prevents two deliveries of the same message from processing the ticket at the same time.

### Ticket resolution and solution embedding

This flow feeds the RAG base: each resolved ticket becomes an embedding in `ticket_solution_embeddings`, used by the search in the previous flow.

```mermaid
sequenceDiagram
    autonumber
    actor frontend as opspilot-front (React + Vite)
    participant controller as TicketController
    participant ticketService as TicketService
    participant listener as OutboxEventListener
    participant postgres as postgres
    participant publisher as OutboxPublisher
    participant rabbitmq as rabbitmq
    participant consumer as TicketResolvedConsumer
    participant embeddingService as TicketSolutionEmbeddingService
    participant ollama as ollama

    frontend->>controller: POST /api/v1/tickets/{ticketId}/resolve (HTTP/REST + JWT)
    controller->>ticketService: resolveTicket
    ticketService->>postgres: UPDATE tickets, INSERT ticket_history (JDBC)
    ticketService->>listener: TicketResolvedEvent and TicketCorrelationRequestedEvent
    listener->>postgres: INSERT outbox_events (BEFORE_COMMIT)
    Note over ticketService,postgres: COMMIT
    controller-->>frontend: 200 OK

    publisher->>rabbitmq: ticket.resolved (AMQP + confirm)
    rabbitmq->>consumer: ticket.solution.embedding (AMQP)
    consumer->>embeddingService: indexTicket(tenantId, ticketId)
    embeddingService->>postgres: short transaction: reads the ticket and compares hash and model
    alt embedding is up to date
        Note over embeddingService: nothing to do
    else embedding missing or outdated
        embeddingService->>ollama: POST /api/embed (HTTP, outside a transaction)
        embeddingService->>postgres: short transaction: stores ticket_solution_embeddings
    end

    opt failure after 3 attempts
        consumer->>rabbitmq: republishes to ticket.solution.embedding.dlq (AMQP)
    end
```

- The content hash and the model name avoid generating the same embedding again on a redelivery.

### Incident correlation and SSE

Similar active tickets from the same tenant, created within a time window, are grouped into a suggested incident. Connected clients only receive an update signal and query the API again.

```mermaid
sequenceDiagram
    autonumber
    actor frontend as opspilot-front (React + Vite)
    participant incidentController as IncidentController
    participant realtime as IncidentRealtimeService
    participant rabbitmq as rabbitmq
    participant consumer as TicketCorrelationConsumer
    participant correlation as IncidentCorrelationService
    participant ollama as ollama
    participant postgres as postgres

    frontend->>incidentController: GET /api/v1/incidents/stream (SSE + JWT)
    incidentController->>realtime: subscribe(tenantId)
    realtime-->>frontend: "connected" event

    Note over rabbitmq: TicketCorrelationRequestedEvent went through the Outbox<br/>(ticket creation, update, status change or resolution)
    rabbitmq->>consumer: ticket.incident.correlation (AMQP)
    consumer->>correlation: process(tenantId, ticketId)
    correlation->>postgres: short transaction: reads the ticket and the stored embedding
    opt embedding missing or outdated
        correlation->>ollama: POST /api/embed (HTTP, outside a transaction)
    end
    correlation->>postgres: lockTenant (serializes the tenant's decisions)
    correlation->>postgres: stores ticket_active_embeddings
    correlation->>postgres: findSimilarActive (pgvector)
    alt group large enough
        correlation->>postgres: creates or updates incidents, incident_tickets, incident_history
        correlation->>realtime: publishAfterCommit
    else inactive ticket or no similar tickets
        correlation->>postgres: removes it from suggestions
    end
    Note over correlation,postgres: COMMIT
    realtime-->>frontend: "incident-updated" event (no incident data)
    frontend->>incidentController: GET /api/v1/incidents (HTTP/REST + JWT)
```

- The SSE event carries no incident data. The client fetches the list through the REST API, which applies the access filters.
- If any ticket in the group is already in a `CONFIRMED` or `INVESTIGATING` incident, correlation leaves it alone: tickets are only attached automatically to `SUGGESTED` incidents.
- The SSE fan-out is kept in memory (`IncidentRealtimeService`). With several replicas, a client only receives events from the replica it is connected to.

## Data model (core)

Only the core tables. All of them have a `tenant_id`, and the foreign keys between domain tables are composite (`tenant_id`, `id`), which prevents linking records from different tenants. Left out, among others: `roles`, `user_roles`, `team_members`, `ticket_comments`, `ticket_history`, `ticket_attachments`, `ticket_sla_alerts` and the auxiliary AI and incident tables.

```mermaid
erDiagram
    tenants ||--o{ users : "owns"
    tenants ||--o{ teams : "owns"
    tenants ||--o{ services : "owns"
    tenants ||--o{ outbox_events : "owns"
    services ||--o{ sla_policies : "defines"
    users ||--o{ tickets : "opens (requester_id)"
    users |o--o{ tickets : "handles (assigned_user_id)"
    teams |o--o{ tickets : "handles (assigned_team_id)"
    services |o--o{ tickets : "affects (service_id)"
    sla_policies |o--o{ tickets : "applies to (sla_policy_id)"
    tickets ||--o| ticket_ai_analyses : "analyzed by"
    tickets ||--o| ticket_solution_embeddings : "resolved produces"
    tickets ||--o| ticket_active_embeddings : "active produces"
    tickets ||--o{ incident_tickets : "takes part in"
    incidents ||--o{ incident_tickets : "groups"

    tenants {
        uuid id PK
        varchar name
    }
    users {
        uuid id PK
        uuid tenant_id FK
        varchar name
        varchar status
    }
    teams {
        uuid id PK
        uuid tenant_id FK
        varchar name
    }
    services {
        uuid id PK
        uuid tenant_id FK
        varchar name
        varchar status
    }
    sla_policies {
        uuid id PK
        uuid tenant_id FK
        uuid managed_service_id FK
        varchar priority
    }
    tickets {
        uuid id PK
        uuid tenant_id FK
        uuid requester_id FK
        uuid assigned_user_id FK
        uuid assigned_team_id FK
        uuid service_id FK
        uuid sla_policy_id FK
        varchar status
        varchar priority
    }
    ticket_ai_analyses {
        uuid id PK
        uuid tenant_id FK
        uuid ticket_id FK
        varchar status
    }
    ticket_solution_embeddings {
        uuid id PK
        uuid tenant_id FK
        uuid ticket_id FK
        vector embedding "vector(768)"
    }
    ticket_active_embeddings {
        uuid id PK
        uuid tenant_id FK
        uuid ticket_id FK
        vector embedding "vector(768)"
    }
    incidents {
        uuid id PK
        uuid tenant_id FK
        uuid service_id FK
        varchar status
    }
    incident_tickets {
        uuid id PK
        uuid tenant_id FK
        uuid incident_id FK
        uuid ticket_id FK
    }
    outbox_events {
        uuid id PK
        uuid tenant_id FK
        varchar event_type
        varchar destination
        jsonb payload
        timestamptz published_at
    }
```
