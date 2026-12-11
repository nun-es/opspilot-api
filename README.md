# OpsPilot API

[![Backend CI](https://github.com/nun-es/opspilot-api/actions/workflows/ci.yml/badge.svg)](https://github.com/nun-es/opspilot-api/actions/workflows/ci.yml)

**Current version:** [v1.0.0](https://github.com/nun-es/opspilot-api/releases/tag/v1.0.0). Web frontend: [OpsPilot Frontend v1.0.0](https://github.com/nun-es/opspilot-front/releases/tag/v1.0.0).

## Overview

OpsPilot is an API for running technical support across multiple organizations. It brings together users, teams, managed services, SLA policies and tickets, and keeps each organization isolated by tenant.

The ticket flow includes change history, comments, assignment, first-response and resolution deadlines, and AI-assisted triage. The analysis uses Ollama and retrieves solutions from similar resolved tickets through vector search in PostgreSQL with pgvector (RAG).

## Technologies

- Java 21;
- Spring Boot 4.1.1, Spring Web MVC, Spring Data JPA, Spring Security and OAuth2 Resource Server;
- Spring Boot Actuator for liveness and readiness probes;
- Maven 3.9.16 through the Maven Wrapper;
- PostgreSQL 17 with pgvector;
- Flyway for database versioning;
- RabbitMQ 4, and optionally Amazon SQS, for asynchronous processing;
- Ollama for analyses and embeddings;
- Springdoc OpenAPI for API documentation;
- MapStruct and Lombok;
- JUnit 5, Mockito and Testcontainers;
- Docker and Docker Compose.

## Architecture

The diagrams follow the idea of the [C4 Model](https://c4model.com/), from the big picture to the details. This section shows the context and the containers. The internal components, the main flows (ticket creation with AI and RAG, solution embeddings, incident correlation with SSE) and the data model are in [docs/architecture.md](docs/architecture.md).

Legend: blue = internal component; dashed gray = external system; green cylinder = database or storage; orange hexagon = broker or queue. Arrows point from the side that starts the communication, and the label names the protocol.

### Context

```mermaid
flowchart LR
    usuarios["Users<br/>ADMIN, MANAGER, AGENT, CUSTOMER"]:::external
    frontend["opspilot-front<br/>(React + Vite)"]:::external
    opspilot["OpsPilot system<br/>opspilot-api, PostgreSQL,<br/>RabbitMQ and Ollama"]:::internal
    smtp["SMTP server<br/>MAIL_HOST"]:::external
    sqs{{"Amazon SQS<br/>(optional)"}}:::queue
    s3[("Amazon S3<br/>(optional)")]:::db

    usuarios -->|"HTTPS"| frontend
    frontend -->|"HTTP/REST + JWT, SSE"| opspilot
    frontend -->|"HTTPS (presigned URL)"| s3
    opspilot -->|"SMTP"| smtp
    smtp -->|"invitation and SLA alert e-mails"| usuarios
    opspilot -->|"AWS SDK (HTTPS)"| sqs
    opspilot -->|"AWS SDK (HTTPS)"| s3

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- **Users:** each organization (tenant) has administrators, managers, agents and customers. All access is limited to the tenant in the JWT.
- **Web frontend:** consumes the API and receives the links from the e-mails (`APP_FRONTEND_URL`). It is not part of this repository: the code is in [nun-es/opspilot-front](https://github.com/nun-es/opspilot-front).
- **Amazon SQS and Amazon S3:** optional. SQS can carry `TicketCreated`, and S3 stores ticket attachments. The default local setup runs without AWS.

### Containers

```mermaid
flowchart LR
    frontend["opspilot-front<br/>(React + Vite)"]:::external
    smtp["SMTP server<br/>MAIL_HOST"]:::external

    subgraph compose["docker-compose.yaml"]
        api["opspilot-api<br/>Spring Boot: REST, consumers and schedulers"]:::internal
        postgres[("postgres<br/>PostgreSQL 17 + pgvector")]:::db
        rabbitmq{{"rabbitmq<br/>exchange opspilot.events"}}:::queue
        ollama["ollama<br/>qwen2.5:3b and nomic-embed-text"]:::internal
        ollamaInit["ollama-init<br/>pulls the models"]:::internal
        backup["postgres-backup<br/>backup profile"]:::internal
    end

    subgraph aws["AWS (docker-compose.aws.yaml)"]
        sqs{{"Amazon SQS<br/>Standard queue for TicketCreated"}}:::queue
        sqsDlq{{"Amazon SQS DLQ<br/>provisioned outside the application"}}:::queue
        s3[("Amazon S3<br/>ticket attachments")]:::db
    end

    frontend -->|"HTTP/REST + JWT, SSE"| api
    frontend -->|"HTTPS PUT/GET (presigned URL)"| s3
    api -->|"JDBC"| postgres
    api -->|"AMQP (publishes and consumes)"| rabbitmq
    api -->|"HTTP /api/generate, /api/embed"| ollama
    api -->|"SQS SendMessage, ReceiveMessage"| sqs
    sqs -->|"RedrivePolicy (maxReceiveCount)"| sqsDlq
    api -->|"S3 presign, HeadObject"| s3
    api -->|"SMTP (STARTTLS)"| smtp
    ollamaInit -->|"HTTP (model pull)"| ollama
    backup -->|"pg_dump"| postgres

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- **opspilot-api:** a single Spring Boot process. Besides the REST API, it runs the RabbitMQ and SQS consumers and the scheduled jobs (Outbox, Outbox cleanup, SLA monitoring and SLA alert publishing). There are no separate workers.
- **postgres:** domain data, embeddings (pgvector) and the Outbox tables. Flyway versions the schema.
- **rabbitmq:** default transport for asynchronous events, with DLQs. The queues are in [docs/architecture.md](docs/architecture.md#queues-consumers-and-dlqs).
- **ollama:** generates the AI analyses and the embeddings. `ollama-init` pulls the models before the API starts.
- **postgres-backup:** on-demand job, described in [PostgreSQL backup and restore](#postgresql-backup-and-restore).

### How it works

The REST API handles authentication, authorization and business rules. Domain data has a `tenant_id`, and queries use the tenant from the JWT to limit access to the authenticated organization. Flyway applies the migrations at startup and Hibernate validates the schema.

Every asynchronous event is stored in the `outbox_events` table in the same transaction as the change that produced it (Transactional Outbox): ticket created, ticket resolved, incident correlation request and user invitation. So an event only exists if the change was committed, and none is lost while the broker is down: it stays pending until it is published. Publishing one of these events outside a transaction raises an error instead of dropping it silently. The invitation token stays in the Outbox only until publication and is removed afterwards, because the database keeps only its hash. SLA alerts follow the same pattern with their own `ticket_sla_alerts` table. Each event records its destination: RabbitMQ by default, or SQS for `TicketCreated`. Changing the provider does not redirect older events. The publisher locks pending batches with `SKIP LOCKED`, waits for the RabbitMQ confirmation or for SQS to accept `SendMessage`, and retries failures with exponential backoff. Delivery is at least once: the stable Outbox id goes in the RabbitMQ `messageId` or in the SQS `eventId` attribute. Consumers tolerate redelivery: AI analysis, embeddings and correlation are idempotent per ticket and tenant; a redelivered invitation may send a duplicate e-mail. The consumer looks up similar resolved tickets with pgvector, sends the context to Ollama and stores the suggestion. When a ticket is resolved, another asynchronous flow generates and stores its embedding. User invitations are also sent through a dedicated queue.

## Amazon SQS: publishing and consuming

Only `TicketCreated` can use SQS. Resolution embeddings, incident correlation, SLA alerts and invitations stay on RabbitMQ, which is still required for the full application. Both transports reuse the same analysis service, without duplicating business rules. **Standard** queues are supported, with a regional HTTPS URL (`https://sqs.<region>.amazonaws.com/<account>/<queue>`; `.amazonaws.com.cn` domain in China), not FIFO.

### Independent Producer and Consumer

| Setting | Default | Effect |
| --- | --- | --- |
| `OPSPILOT_TICKET_CREATED_PROVIDER` | `rabbitmq` | Destination of new Outbox events: `rabbitmq` or `sqs` |
| `OPSPILOT_AWS_SQS_ENABLED` | `false` | Creates the AWS client and the SQS Producer |
| `AWS_REGION` | `us-east-1` | Client region, matching the URL |
| `OPSPILOT_AWS_SQS_QUEUE_URL` | empty | URL of the existing main queue |
| `OPSPILOT_AWS_SQS_CONSUMER_ENABLED` | `false` | Enables consumption and the required DLQ validation |
| `OPSPILOT_AWS_SQS_VERIFY_ON_STARTUP` | `false` | Extra diagnosis of the queue attributes |
| `OPSPILOT_AWS_SQS_DLQ_MAX_RECEIVE_COUNT` | `5` | Must match `RedrivePolicy.maxReceiveCount` |
| `OPSPILOT_AWS_SQS_CONSUMER_WAIT_TIME` | `20s` | Long polling |
| `OPSPILOT_AWS_SQS_VISIBILITY_TIMEOUT` | `120s` | Invisibility per receive/extension |
| `OPSPILOT_AWS_SQS_VISIBILITY_EXTENSION_INTERVAL` | `60s` | Interval between extensions |
| `OPSPILOT_AWS_SQS_MAX_PROCESSING_DURATION` | `5m` | Budget for extensions and acknowledgement |
| `AI_PROCESSING_LEASE_DURATION` | `6m` | Processing reservation in PostgreSQL |

Selecting `sqs` requires the integration to be enabled, the Producer to be available and a valid URL at startup, even with the Consumer turned off. This Producer validation is local: it does not test credentials or per-send authorization. Later network, credential or authorization errors are handled by the Outbox retry.

The Consumer can be turned off temporarily (`OPSPILOT_AWS_SQS_CONSUMER_ENABLED=false`) without stopping publication. It can also stay on with the `rabbitmq` provider to drain older messages. Disabling the whole integration requires the `rabbitmq` provider, the Consumer turned off and `OPSPILOT_AWS_SQS_ENABLED=false`. SQS events already pending in the Outbox need the integration to stay available until they are published; they are not redirected automatically.

### Idempotency, lease and visibility

The Consumer uses long polling, a concurrency of one message per instance, and validates the JSON body and the `eventId`, `eventType`, `tenantId` and `aggregateId` attributes. It deletes the message only after storing the analysis and checking the visibility budget. A repeated delivery of a completed analysis does not call the AI again.

Preparation uses PostgreSQL locks and stores an exclusive token with a six-minute lease. Completion, release and failure by the owner respect the current token. A terminal decision after exhausting attempts never removes another worker's active claim. Expired claims can be taken over with a new token; the old worker loses the right to change the work.

The 120-second invisibility is extended every 60 seconds while the five-minute budget lasts. The six-minute lease gives extra margin for persistence and recovery. Startup requires `processing lease > max processing duration`, `extension interval + 10s < visibility timeout` and `(maxReceiveCount - 1) × visibility timeout > processing lease`, to allow one attempt after an abandoned reservation expires. Times sent to SQS use whole seconds.

The five-minute budget does not forcibly stop queries or AI calls: when it is exceeded, the message is not acknowledged and the extensions stop. An external operation that already started may continue. Also adjust the Ollama and database timeouts if you change these limits.

### Timeouts and retries

There is a single SQS client and a shared HTTP pool. The limits below are defined in `SqsTimeouts`; the SDK makes at most three attempts per call, always within the total budget. The HTTP connection and pool acquisition timeout is 2s; the socket timeout is 25s, enough for 20s long polling. For short operations, the API attempt limit stops the call before the socket timeout.

| Operation | Per attempt | Total, including retries |
| --- | --- | --- |
| `SendMessage` | 5s | 15s |
| `ReceiveMessage` | 25s | 55s |
| `DeleteMessage` | 5s | 15s |
| `ChangeMessageVisibility` | 3s | 10s |
| `GetQueueAttributes` | 5s | 15s |

The publication timeout limits each send inside the Outbox transaction, not the whole batch. A failed publication schedules a new send with backoff. Polling failures use a backoff from 1s up to 30s. Processing failures keep the message in the queue for a new delivery after visibility expires; SQS controls the processing retries and the DLQ.

### DLQ and reconciliation

Before polling starts, the Consumer only calls `GetQueueAttributes(RedrivePolicy)` on the main queue. The policy must contain a `maxReceiveCount` equal to the application's and a valid `deadLetterTargetArn`, pointing to a different Standard queue in the same account and region. A missing, invalid, mismatched or inaccessible policy stops startup with a clear error, even with `VERIFY_ON_STARTUP=false`. The application does not create or change queues or IAM policies. The read permission is `sqs:GetQueueAttributes` on the main queue, already used by the diagnosis; reading or consuming the DLQ is not needed for this validation.

The syntactic ARN check does not prove that the target DLQ exists, nor its retention or permissions. Those belong to the infrastructure provisioning. Changes made in AWS after startup also require revalidation or a restart.

On the last processing failure, the application tries to mark the analysis as `FAILED`, keeping completed analyses and active claims. There is a non-transactional boundary between PostgreSQL and SQS: a process crash, the database being unavailable on the last delivery, an invalid message, receives running out during an active claim, or a later policy change can leave a message in the DLQ with a `PENDING` analysis (or no analysis). There is no automatic reconciler at this stage. Inspect the DLQ and the logs, check the state per ticket/tenant, wait for active claims to expire, and do a supervised reconciliation or redrive. Never remove a valid claim to force reconciliation.

At-least-once delivery also allows a duplicate publication after a send timeout or a crash before the Outbox commit, and a redelivery after a database success followed by a `DeleteMessage` failure. Tokens and idempotency protect persistence, but they do not promise that the external model call runs only once.

### Local development

The default local setup still runs without AWS: create `.env` from `.env.example` and run `docker compose up --build -d`. To use SQS, the main queue and the DLQ must already exist; configure the policy outside the application. Set the real URL and the local AWS config/cache paths in `.env`, without committing credentials. The SDK uses the default credential chain (local profile, workload identity or role, depending on the environment).

To run with the AWS override, set in `.env`:

```dotenv
OPSPILOT_TICKET_CREATED_PROVIDER=sqs
OPSPILOT_AWS_SQS_CONSUMER_ENABLED=true
OPSPILOT_AWS_SQS_DLQ_MAX_RECEIVE_COUNT=5
AWS_PROFILE=opspilot
AWS_REGION=us-east-1
# Set OPSPILOT_AWS_SQS_QUEUE_URL and the existing local AWS paths.
```

```bash
docker compose -f docker-compose.yaml -f docker-compose.aws.yaml up --build -d
```

The override enables the SQS client and mounts AWS config/cache from outside the repository. To run directly on the JVM, load your environment and also set `OPSPILOT_AWS_SQS_ENABLED=true` before `./mvnw spring-boot:run`. Running this way with the Consumer enabled calls AWS at startup; the automated tests use mocks or loopback HTTP and make no real AWS calls.

## Features

- organization creation with the first administrator user;
- stateless JWT authentication and role-based authorization (`ADMIN`, `MANAGER`, `AGENT` and `CUSTOMER`);
- user invitation and activation by token;
- multi-tenant isolation of users, teams, services, SLAs and tickets;
- management of teams, members and managed services;
- ticket creation, lookup and update, with assignment to a user or team;
- ticket comments and chronological change history;
- SLA policies per service and priority, with first-response and resolution deadlines;
- asynchronous ticket analysis by Ollama, suggesting priority, type, team and actions;
- review of AI suggestions, with accept or reject;
- RAG with up to five similar resolved tickets, filtered by tenant and vector similarity;
- retry and dead-letter queues for failures in AI processing, embeddings, incident correlation, SLA alerts and invitations.

### Incident Containment Copilot

`GET /api/v1/incidents/{id}/containment` returns indicators and priorities calculated from the tickets the user can see. The SLA states use the due dates and warning times already stored on the tickets, the same ones used by monitoring. The endpoint does not call the AI model.

`POST /api/v1/incidents/{id}/containment/recommendations` requests up to three investigation actions. The historical search reuses the RAG of resolved solutions and filters the results by the user's access before sending them to the model. Evidence IDs returned by the AI are validated against that set. The result is stored per user and incident, reused while the context does not change, and expires after 30 minutes. Provider failures return the operational summary with `analysisStatus=UNAVAILABLE`.

Both endpoints require `ADMIN`, `MANAGER` or `AGENT` and keep visibility per tenant and per ticket. The recommendations are informational; no action runs automatically.

## Known limitations

These limitations are decisions of this version, not oversights. Each item states the impact and how to deal with it.

- **Real-time incident updates (SSE) work with a single replica.** `IncidentRealtimeService` keeps the connections in memory. With several API instances, a client only receives the events produced on the instance it is connected to. To scale out, these events would need to be distributed across replicas, for example through RabbitMQ. Since the event carries no data, the client can also reload the list through the REST API.
- **DLQ reprocessing is manual.** No component consumes the RabbitMQ DLQs (`*.dlq`) or the SQS DLQ. Messages stay there until someone inspects and resends them: on RabbitMQ, through the management UI (`http://localhost:15672`) with a tool such as the Shovel plugin; on SQS, through the AWS redrive. The SQS case is detailed in [DLQ and reconciliation](#dlq-and-reconciliation).
- **An invitation may arrive twice.** Delivery is at least once. If SMTP accepts the e-mail and the message acknowledgement is lost, the invitation is sent again. Both e-mails have the same activation link.
- **The AI model call may repeat.** Idempotency protects the data in the database, but in some failure scenarios a redelivery calls Ollama again for the same ticket. The scenarios are in [DLQ and reconciliation](#dlq-and-reconciliation).
- **`TicketCreated` handles failures differently on RabbitMQ and SQS.** On RabbitMQ, the application makes 3 attempts, with a backoff from 1s to 5s, and these values are fixed in the code. On SQS, AWS is in control: the message comes back after the visibility timeout and goes to the DLQ after `OPSPILOT_AWS_SQS_DLQ_MAX_RECEIVE_COUNT` receives (default `5`). Switching transport changes how many times the analysis is attempted and how long it takes to reach the DLQ.
- **A message in retry holds its queue during the backoff.** The RabbitMQ consumer retry runs on the listener thread itself, and each queue has one consumer per instance. While a message waits for its next attempt (a few seconds with the default values), the other messages in the same queue wait.
- **JWTs cannot be revoked.** Tokens are stateless and stay valid until they expire (`OPSPILOT_JWT_TTL`, default `1h`). Changing the password does not invalidate tokens already issued. To invalidate all of them at once, change `OPSPILOT_JWT_SECRET`; this signs out every user.

## Prerequisites

To run the whole application with containers:

- Docker Engine with the Docker Compose plugin.

To run the API or the build locally:

- JDK 21;
- a running Docker Engine for PostgreSQL, RabbitMQ, Ollama and the integration tests;
- Git, to get the project.

You do not need to install Maven: the repository includes `mvnw` and pins Maven 3.9.16.

## Environment setup

Create the local configuration file from the example:

```bash
cp .env.example .env
```

Docker Compose reads `.env` automatically. The values committed in `.env.example` are local examples only and are not real credentials. Before using another environment, change the passwords and set a valid SMTP account if you want to send invitation e-mails.

| Variable | Purpose | Local example |
| --- | --- | --- |
| `POSTGRES_DB` | Database name | `opspilot` |
| `POSTGRES_USER` | PostgreSQL user | `opspilot` |
| `POSTGRES_PASSWORD` | PostgreSQL password | `change-me-local-only` |
| `RABBIT_USER` | RabbitMQ user | `opspilot` |
| `RABBIT_PASS` | RabbitMQ password | `change-me-local-only` |
| `OUTBOX_PUBLISH_INTERVAL_MS` | Interval of the pending event publisher | `1000` |
| `OUTBOX_BATCH_SIZE` | Maximum number of events per batch | `100` |
| `OUTBOX_PUBLISHER_CONFIRM_TIMEOUT` | Maximum wait for the RabbitMQ confirmation | `5s` |
| `OUTBOX_CLEANUP_RETENTION` | How long published events stay in the Outbox before deletion (pending events are never deleted) | `7d` |
| `OUTBOX_CLEANUP_INTERVAL_MS` | Interval of the published event cleanup | `3600000` |
| `OUTBOX_CLEANUP_BATCH_SIZE` | Events deleted per transaction during cleanup | `1000` |
| `MAIL_HOST` | SMTP server | `smtp.gmail.com` |
| `MAIL_PORT` | SMTP port (STARTTLS) | `587` |
| `MAIL_USERNAME` | SMTP user and sender | `dev@example.com` |
| `MAIL_PASSWORD` | SMTP account password | `not-a-real-password` |
| `APP_FRONTEND_URL` | URL used in activation links | `http://localhost:3000` |
| `OLLAMA_BASE_URL` | Ollama URL as seen by the API in Compose | `http://ollama:11434` |
| `OLLAMA_MODEL` | Ticket analysis model | `qwen2.5:3b` |
| `OLLAMA_EMBEDDING_MODEL` | 768-dimension embedding model | `nomic-embed-text` |
| `RAG_MIN_SIMILARITY` | Minimum similarity between `0` and `1` | `0.75` |
| `BACKUP_RETENTION_DAYS` | Retention, in days, of the dumps created by the backup service | `14` |
| `OPSPILOT_AWS_S3_ENABLED` | Enables ticket attachments (upload through a presigned S3 URL). With `false`, the `/api/v1/tickets/{ticketId}/attachments` endpoints do not exist and `GET /api/v1/features` returns `ticketAttachmentsEnabled: false` | `false` |
| `OPSPILOT_JWT_SECRET` | JWT signing secret (HS256, at least 32 characters) | `change-me-local-only-jwt-secret-0123456789` |
| `OPSPILOT_JWT_TTL` | Access token lifetime | `1h` |
| `OPSPILOT_AWS_S3_BUCKET` | S3 bucket for attachments; required when `OPSPILOT_AWS_S3_ENABLED=true` | empty |

`.env` is ignored by Git. Do not store tokens, real passwords or other secrets in `.env.example`.

JWTs are signed with HS256 using `OPSPILOT_JWT_SECRET`. Because the secret comes from configuration, tokens stay valid across restarts and replicas. The API does not start if the secret is missing or shorter than 32 bytes. In production, use a random value (for example, `openssl rand -base64 48`); changing it invalidates every token already issued. Validation checks the signature, the expiration and the `iss` claim (`OPSPILOT_JWT_ISSUER`, default `opspilot`).

## Running with Docker Compose

With `.env` configured, build and start the API and its dependencies:

```bash
docker compose up --build -d
docker compose ps
```

On the first run, the `ollama-init` service pulls the models set in `.env`; this can take a few minutes. Follow the startup with:

```bash
docker compose logs -f ollama-init app
```

Exposed services:

| Service | Address |
| --- | --- |
| API | `http://localhost:8080` |
| PostgreSQL | `localhost:5432` |
| RabbitMQ | `localhost:5672` |
| RabbitMQ Management | `http://localhost:15672` |
| Ollama | `http://localhost:11434` |

The API container is only considered healthy when the readiness probe confirms the application, PostgreSQL and RabbitMQ. Check the state with `docker compose ps`.

To stop the containers and keep the volumes:

```bash
docker compose down
```

To also remove the local PostgreSQL data and the Ollama models:

```bash
docker compose down -v
```

This last command deletes the development volumes.

## Running locally

You can run only the API on the local JVM and keep the infrastructure in Docker:

```bash
cp .env.example .env
docker compose up -d postgres rabbitmq ollama ollama-init

set -a
source .env
set +a

SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/${POSTGRES_DB}" \
SPRING_DATASOURCE_USERNAME="${POSTGRES_USER}" \
SPRING_DATASOURCE_PASSWORD="${POSTGRES_PASSWORD}" \
SPRING_RABBITMQ_HOST=localhost \
SPRING_RABBITMQ_PORT=5672 \
OLLAMA_BASE_URL=http://localhost:11434 \
./mvnw spring-boot:run
```

Flyway creates and updates the schema automatically. To wait for the model download before testing the AI analysis, use `docker compose logs -f ollama-init`.

## Tests and build

The suite uses Testcontainers to start PostgreSQL with pgvector and RabbitMQ, so Docker must be running. Ollama calls are mocked in the tests and no AI model is downloaded.

Run the tests:

```bash
./mvnw test
```

Run the same check as the CI, including clean, compile, tests and packaging:

```bash
./mvnw --batch-mode --no-transfer-progress clean verify
```

Build the package without running the tests:

```bash
./mvnw -DskipTests package
```

The artifact is created at `target/opspilot-api-0.0.1-SNAPSHOT.jar`.

## Health checks

Actuator exposes only health information and never includes internal details in the anonymous response:

```bash
curl --fail http://localhost:8080/actuator/health/liveness
curl --fail http://localhost:8080/actuator/health/readiness
```

- **Liveness** reports whether the Spring process is working and does not depend on PostgreSQL, RabbitMQ, SMTP or Ollama.
- **Readiness** reports `UP` only when the application is ready and the PostgreSQL and RabbitMQ checks are healthy. When they are unavailable, it returns HTTP 503.

Only `/actuator/health/liveness` and `/actuator/health/readiness` are public. The aggregate `/actuator/health` endpoint stays protected by authentication. SMTP and Ollama are not part of readiness because they are not needed to accept every synchronous API request.

## PostgreSQL backup and restore

The scripts in `scripts/` use the PostgreSQL custom format, restricted permissions and authentication through the environment, a `.pgpass` file or a service file. The password must not be passed on the command line or written to logs.

### Create a backup

With the Compose infrastructure running, run the on-demand service (the `backup` profile does not start automatically):

```bash
docker compose --profile backup run --rm postgres-backup
```

The validated dump is saved to `backups/opspilot_<UTC-date-time>.dump`. The script first writes a `.partial` file, validates the catalog with `pg_restore --list` and only then does the atomic rename. Incomplete files are removed and never get the final extension. Retention only considers valid dumps of the database and uses `BACKUP_RETENTION_DAYS`.

You can also use the PostgreSQL tools installed on the host:

```bash
PGHOST=localhost \
PGPORT=5432 \
PGDATABASE=opspilot \
PGUSER=opspilot \
BACKUP_DIR="$PWD/backups" \
BACKUP_RETENTION_DAYS=14 \
./scripts/backup-postgres.sh
```

Set the password in `~/.pgpass` with `0600` permissions, or provide `PGPASSWORD` only in the process environment. Use a `pg_dump` version compatible with the PostgreSQL 17 server; the backup container already ensures this compatibility.

### Restore without overwriting data

The restore refuses databases with existing tables, checks that pgvector is available and does not use `--clean` or `--create`. Deliberately create an empty database with another name:

```bash
set -a
source .env
set +a

docker compose exec postgres createdb -U "$POSTGRES_USER" opspilot_restore
docker compose --profile backup run --rm \
  -e PGDATABASE=opspilot_restore \
  -e RESTORE_CONFIRMATION="RESTORE opspilot_restore" \
  postgres-backup \
  /scripts/restore-postgres.sh /backups/opspilot_YYYYMMDDTHHMMSSZ.dump
```

Without `RESTORE_CONFIRMATION`, the script requires the phrase `RESTORE <database>` to be typed interactively. If the database already has objects, the operation stops before `pg_restore`.

### Validate a backup in isolation

The command below creates a temporary database with a random name, restores the file in a single transaction, checks the tables and pgvector, and removes only that temporary database. `--yes` is required to authorize this isolated cycle:

```bash
docker compose --profile backup run --rm postgres-backup \
  /scripts/validate-postgres-backup.sh /backups/opspilot_YYYYMMDDTHHMMSSZ.dump --yes
```

The `scripts/backup.cron.example` file contains a disabled scheduling example. Copy it deliberately into the backup user's crontab and adjust paths and authentication; the project does not enable it.

Local backups do not replace encrypted copies in external storage, periodic recovery tests, monitoring of the runs, and a disaster recovery policy with defined RPO/RTO.

## API documentation

With the application running, Swagger UI is available at:

- `http://localhost:8080/swagger-ui.html`

The OpenAPI document in JSON is available at:

- `http://localhost:8080/v3/api-docs`

The public endpoints let you create an organization, sign in and activate an account. For the other endpoints, get the JWT from `POST /api/v1/auth/login` and use `Authorization: Bearer <token>` or the **Authorize** button in Swagger UI.

The authenticated account's profile is available at `GET /api/v1/auth/me`. Users can change only their own name with `PATCH /api/v1/users/me` and change their own password with `POST /api/v1/users/me/change-password`, providing the current password. After a password change, the frontend ends the session and asks for a new login. Since JWTs are stateless and there is no revocation at this stage, previously issued tokens may stay valid until they expire.

## Continuous integration

The **Backend CI** workflow runs on pushes to `main` and on pull requests targeting `main`. On an Ubuntu runner, it:

1. sets up JDK 21 Temurin;
2. restores the Maven dependency cache;
3. runs `clean verify` with the Maven Wrapper;
4. compiles, runs all tests and packages the application.

The integration tests use the Docker available on the GitHub Actions runner to create their own containers. The workflow uses no private credentials and does not download Ollama models.

## End-to-end tests and local demo

The Playwright tests live in the `opspilot-front` repository. For the integrated scenarios, start PostgreSQL and RabbitMQ and run the API without starting the asynchronous consumers; this avoids depending on Ollama while keeping real authentication, authorization, tickets and tenant isolation:

```bash
docker compose up -d postgres rabbitmq

set -a
source .env
set +a

SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/${POSTGRES_DB}" \
SPRING_DATASOURCE_USERNAME="${POSTGRES_USER}" \
SPRING_DATASOURCE_PASSWORD="${POSTGRES_PASSWORD}" \
SPRING_RABBITMQ_LISTENER_SIMPLE_AUTO_STARTUP=false \
./mvnw spring-boot:run
```

In another terminal, follow the E2E section of the frontend README. Each integrated test creates its own organization and data, without using real accounts. The frontend's manual **End-to-end tests** workflow accepts the backend branch, tag or commit to validate.

For a full demo, run `docker compose up --build -d`, wait for the API and the models to become healthy, and start the frontend with `npm run dev`. Create an initial organization through Swagger with `POST /api/v1/organizations`, sign in on the `/login` page, and then register a service, an SLA policy and tickets through the UI. This sequence only uses disposable local data; `docker compose down` keeps the volumes.
