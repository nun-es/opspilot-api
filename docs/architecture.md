# Arquitetura do OpsPilot API

Este documento detalha a arquitetura do OpsPilot API, do geral para o específico, seguindo a ideia do [C4 Model](https://c4model.com/). Os diagramas de contexto e de containers estão no [README](../README.md#arquitetura); aqui ficam os componentes, os fluxos principais e o modelo de dados.

Os nomes nos diagramas são os mesmos do código (classes, filas, tabelas e serviços do `docker-compose.yaml`).

## Sumário

- [Legenda](#legenda)
- [Componentes](#componentes)
  - [Domínios e camadas](#domínios-e-camadas)
  - [Transactional Outbox](#transactional-outbox)
  - [Filas, consumers e DLQs](#filas-consumers-e-dlqs)
- [Fluxos principais](#fluxos-principais)
  - [Criação de ticket e análise de IA com RAG](#criação-de-ticket-e-análise-de-ia-com-rag)
  - [Resolução de ticket e embedding da solução](#resolução-de-ticket-e-embedding-da-solução)
  - [Correlação de incidentes e SSE](#correlação-de-incidentes-e-sse)
- [Modelo de dados (núcleo)](#modelo-de-dados-núcleo)

## Legenda

Todos os diagramas usam as mesmas cores e formas. As setas indicam quem inicia a comunicação, e o rótulo diz o protocolo ou o mecanismo.

```mermaid
flowchart LR
    interno["Componente interno"]:::internal
    externo["Sistema externo"]:::external
    banco[("Banco ou armazenamento")]:::db
    fila{{"Broker, exchange ou fila"}}:::queue

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

## Componentes

O projeto é um único módulo Maven e um único processo Spring Boot. Os consumers do RabbitMQ e do SQS e os jobs agendados rodam dentro do container `opspilot-api`. O código segue camadas: `controller` → `service` → `repository` → `model`. DTOs (`dto`) e mappers MapStruct (`mapper`) ficam entre controller e service, e as exceções de domínio são convertidas em `ProblemDetail` pelo `GlobalExceptionHandler`.

### Domínios e camadas

Cada caixa agrupa os controllers e services de um domínio. As setas mostram dependências diretas entre domínios (chamada de método Java). Todos os domínios acessam o banco por `repository` e leem tenant e papéis do JWT por `security`; essas setas estão resumidas no grupo.

```mermaid
flowchart LR
    messaging["messaging<br/>Outbox, producers,<br/>consumers e recoverers"]:::internal

    subgraph dominios["Domínios (controller → service)"]
        direction TB
        identidade["Identidade<br/>AuthController, UserController, OrganizationController<br/>AuthService, UserService, UserInvitationService,<br/>ProfileService, OrganizationService"]:::internal
        catalogo["Catálogo<br/>TeamController, TeamMemberController,<br/>ManagedServiceController, SlaPolicyController<br/>TeamService, TeamMemberService,<br/>ManagedServiceService, SlaPolicyService"]:::internal
        tickets["Tickets<br/>TicketController, TicketAttachmentController, FeaturesController<br/>TicketService, TicketCommentService,<br/>TicketHistoryService, TicketAttachmentService"]:::internal
        ia["IA de tickets (RAG)<br/>TicketAiController<br/>TicketAiService, TicketSimilarityService,<br/>TicketSolutionEmbeddingService, TicketAiAnalysisPersistenceService"]:::internal
        incidentes["Incidentes<br/>IncidentController<br/>IncidentService, IncidentCorrelationService,<br/>IncidentContainmentCopilotService,<br/>IncidentContainmentPriorityService, IncidentRealtimeService"]:::internal
        sla["SLA<br/>TicketSlaAlertController, SlaMonitoringScheduler<br/>SlaMonitoringService, SlaAlertProcessingService,<br/>SlaAlertFailureService, TicketSlaAlertService"]:::internal
        dashboard["Dashboard<br/>DashboardController, DashboardService"]:::internal
    end

    subgraph infra["Infraestrutura"]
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
    tickets -->|"URL pré-assinada"| storage
    sla --> mail
    dominios -->|"JWT, TicketAuthorizationPolicy"| security
    dominios -->|"chamada Java"| repository

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- **Identidade:** login, ativação de conta por convite, perfil e criação da organização (tenant).
- **Catálogo:** equipes, membros, serviços gerenciados e políticas de SLA.
- **Tickets:** ciclo de vida do ticket, comentários, histórico e anexos. Toda autorização passa pelo `TicketAuthorizationPolicy`. O `FeaturesController` informa se os anexos (S3) estão ativos.
- **IA de tickets (RAG):** sugere prioridade, tipo e equipe com base em tickets resolvidos semelhantes. O agente aceita ou rejeita a sugestão.
- **Incidentes:** agrupa tickets ativos semelhantes em incidentes sugeridos, gera recomendações de contenção e avisa os clientes por SSE.
- **SLA:** detecta prazos estourados e envia alertas por e-mail.
- **Dashboard:** consultas agregadas por tenant.

### Transactional Outbox

Todo evento enviado ao broker é gravado primeiro no banco, na mesma transação da mudança que o gerou. Um job publica os eventos pendentes depois. Os alertas de SLA seguem a mesma ideia com a própria tabela `ticket_sla_alerts`.

```mermaid
flowchart LR
    subgraph gravacao["Gravação (mesma transação da mudança)"]
        ticketService["TicketService"]:::internal
        listener["OutboxEventListener<br/>BEFORE_COMMIT"]:::internal
        userService["UserService"]:::internal
    end

    outbox[("outbox_events")]:::db

    subgraph publicacao["Publicação (agendada)"]
        scheduler["OutboxPublisherScheduler"]:::internal
        publisher["OutboxPublisher<br/>retry com backoff"]:::internal
        cleanup["OutboxCleanup"]:::internal
        rabbitPublisher["RabbitOutboxEventPublisher"]:::internal
        sqsProducer["SqsTicketCreatedProducer"]:::internal
    end

    exchange{{"opspilot.events"}}:::queue
    sqs{{"Amazon SQS"}}:::queue

    subgraph slaOutbox["Alertas de SLA"]
        slaScheduler["SlaMonitoringScheduler"]:::internal
        slaAlerts[("ticket_sla_alerts")]:::db
        slaPublisher["SlaAlertPublisher"]:::internal
    end

    ticketService -->|"ApplicationEvent"| listener
    listener -->|"JDBC INSERT"| outbox
    userService -->|"JDBC INSERT (convite)"| outbox
    scheduler -->|"a cada 1s"| publisher
    scheduler -->|"a cada 1h"| cleanup
    publisher -->|"JDBC FOR UPDATE SKIP LOCKED"| outbox
    cleanup -->|"JDBC DELETE publicados antigos"| outbox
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

- `TicketService` publica `TicketCreatedEvent`, `TicketResolvedEvent` e `TicketCorrelationRequestedEvent` como eventos do Spring. O `OutboxEventListener` grava cada um em `outbox_events` antes do commit.
- `UserService` grava o convite (`user.invited`) direto pelo `OutboxEventRepository`.
- Cada evento guarda seu destino. Só `TicketCreated` pode ir para o SQS (`OPSPILOT_TICKET_CREATED_PROVIDER=sqs`); os demais vão sempre para o RabbitMQ.
- A entrega é pelo menos uma vez: o id do evento segue como `messageId` (RabbitMQ) ou atributo `eventId` (SQS), e os consumers são idempotentes.

### Filas, consumers e DLQs

Todas as filas do RabbitMQ recebem mensagens da exchange direta `opspilot.events`. Cada caixa de fila mostra também a routing key e a DLQ.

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

- **RabbitMQ:** cada consumer tenta 3 vezes com backoff exponencial. Falhas permanentes, como credencial SMTP inválida nos e-mails, não são repetidas. Quando as tentativas acabam, ou na falha permanente, um `MessageRecoverer` republica a mensagem na DLQ. Para análise de IA e alertas de SLA, os recoverers (`TicketAiDeadLetterRecoverer`, `SlaAlertDeadLetterRecoverer`) também marcam o registro como `FAILED` antes de republicar.
- **SQS:** a mensagem só é apagada depois do sucesso. Em caso de falha, ela volta à fila quando o visibility timeout expira. Depois de `maxReceiveCount` recebimentos, a própria AWS move a mensagem para a DLQ. A aplicação não cria a DLQ; ela só valida a `RedrivePolicy` no startup.

## Fluxos principais

### Criação de ticket e análise de IA com RAG

O ticket e o evento são gravados juntos. A análise roda depois, de forma assíncrona. As chamadas ao Ollama acontecem fora de transações do banco.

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
    Note over ticketService,postgres: COMMIT: ticket e evento na mesma transação
    controller-->>frontend: 201 Created

    loop OutboxPublisherScheduler, a cada 1s
        publisher->>postgres: lockPendingForPublication (FOR UPDATE SKIP LOCKED)
        publisher->>rabbitmq: ticket.created via RabbitOutboxEventPublisher (AMQP + confirm)
        publisher->>postgres: markPublished, ou markFailed com backoff
    end
    Note over publisher,rabbitmq: Com provider SQS, o SqsTicketCreatedProducer envia ao Amazon SQS<br/>e o SqsTicketCreatedConsumer chama o mesmo TicketAiService.

    rabbitmq->>consumer: ticket.ai.analysis (AMQP)
    consumer->>aiService: analyze(ticketId, tenantId)
    aiService->>postgres: prepare: reserva a análise (lease)
    aiService->>similarity: findSimilarTickets
    similarity->>ollama: POST /api/embed (HTTP)
    similarity->>postgres: busca por similaridade em ticket_solution_embeddings (pgvector)
    aiService->>ollama: POST /api/generate com os tickets semelhantes (HTTP)
    aiService->>postgres: complete: grava ticket_ai_analyses

    opt falha depois de 3 tentativas, ou falha permanente
        consumer->>recoverer: recover
        recoverer->>postgres: markFailed
        recoverer->>rabbitmq: republica em ticket.ai.analysis.dlq (AMQP)
    end
```

- Na mesma transação da criação também é gravado um `TicketCorrelationRequestedEvent`, que inicia o [fluxo de correlação](#correlação-de-incidentes-e-sse).
- Falhas transitórias são repetidas com backoff (1s, 2s, até 5s). `AiProviderPermanentException` e `TicketNotFoundException` vão direto ao recoverer.
- O lease em `ticket_ai_analyses` impede que duas entregas da mesma mensagem processem o ticket ao mesmo tempo.

### Resolução de ticket e embedding da solução

Este fluxo alimenta a base do RAG: cada ticket resolvido vira um embedding em `ticket_solution_embeddings`, usado na busca do fluxo anterior.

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
    ticketService->>listener: TicketResolvedEvent e TicketCorrelationRequestedEvent
    listener->>postgres: INSERT outbox_events (BEFORE_COMMIT)
    Note over ticketService,postgres: COMMIT
    controller-->>frontend: 200 OK

    publisher->>rabbitmq: ticket.resolved (AMQP + confirm)
    rabbitmq->>consumer: ticket.solution.embedding (AMQP)
    consumer->>embeddingService: indexTicket(tenantId, ticketId)
    embeddingService->>postgres: transação curta: lê o ticket e compara hash e modelo
    alt embedding já está atualizado
        Note over embeddingService: nada a fazer
    else embedding ausente ou desatualizado
        embeddingService->>ollama: POST /api/embed (HTTP, fora de transação)
        embeddingService->>postgres: transação curta: grava ticket_solution_embeddings
    end

    opt falha depois de 3 tentativas
        consumer->>rabbitmq: republica em ticket.solution.embedding.dlq (AMQP)
    end
```

- O hash do conteúdo e o nome do modelo evitam gerar o mesmo embedding de novo numa reentrega.

### Correlação de incidentes e SSE

Tickets ativos e semelhantes, do mesmo tenant e criados numa janela de tempo, são agrupados em um incidente sugerido. Os clientes conectados recebem só um sinal de atualização e consultam a API de novo.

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
    realtime-->>frontend: evento "connected"

    Note over rabbitmq: TicketCorrelationRequestedEvent passou pelo Outbox<br/>(criação, edição, mudança de status ou resolução do ticket)
    rabbitmq->>consumer: ticket.incident.correlation (AMQP)
    consumer->>correlation: process(tenantId, ticketId)
    correlation->>postgres: transação curta: lê o ticket e o embedding salvo
    opt embedding ausente ou desatualizado
        correlation->>ollama: POST /api/embed (HTTP, fora de transação)
    end
    correlation->>postgres: lockTenant (serializa decisões do tenant)
    correlation->>postgres: grava ticket_active_embeddings
    correlation->>postgres: findSimilarActive (pgvector)
    alt grupo grande o bastante
        correlation->>postgres: cria ou atualiza incidents, incident_tickets, incident_history
        correlation->>realtime: publishAfterCommit
    else ticket inativo ou sem tickets semelhantes
        correlation->>postgres: remove das sugestões
    end
    Note over correlation,postgres: COMMIT
    realtime-->>frontend: evento "incident-updated" (sem dados do incidente)
    frontend->>incidentController: GET /api/v1/incidents (HTTP/REST + JWT)
```

- O evento SSE não carrega dados do incidente. O cliente busca a lista pela API REST, que aplica os filtros de acesso.
- Se algum ticket do grupo já está num incidente `CONFIRMED` ou `INVESTIGATING`, a correlação não mexe nele: tickets só são associados automaticamente a incidentes `SUGGESTED`.
- O fan-out do SSE fica em memória (`IncidentRealtimeService`). Com várias réplicas, um cliente só recebe eventos da réplica em que está conectado.

## Modelo de dados (núcleo)

Só as tabelas centrais. Todas têm `tenant_id`, e as chaves estrangeiras entre tabelas de domínio são compostas (`tenant_id`, `id`), o que impede relacionar registros de tenants diferentes. Ficam de fora, entre outras, `roles`, `user_roles`, `team_members`, `ticket_comments`, `ticket_history`, `ticket_attachments`, `ticket_sla_alerts` e as tabelas auxiliares de IA e incidentes.

```mermaid
erDiagram
    tenants ||--o{ users : "possui"
    tenants ||--o{ teams : "possui"
    tenants ||--o{ services : "possui"
    tenants ||--o{ outbox_events : "possui"
    services ||--o{ sla_policies : "define"
    users ||--o{ tickets : "abre (requester_id)"
    users |o--o{ tickets : "atende (assigned_user_id)"
    teams |o--o{ tickets : "atende (assigned_team_id)"
    services |o--o{ tickets : "afeta (service_id)"
    sla_policies |o--o{ tickets : "aplica (sla_policy_id)"
    tickets ||--o| ticket_ai_analyses : "analisado por"
    tickets ||--o| ticket_solution_embeddings : "resolvido gera"
    tickets ||--o| ticket_active_embeddings : "ativo gera"
    tickets ||--o{ incident_tickets : "participa"
    incidents ||--o{ incident_tickets : "agrupa"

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
