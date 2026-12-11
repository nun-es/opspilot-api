# CLAUDE.md

Multi-tenant technical support API (tickets, SLA, incidents) with AI triage (Ollama + RAG with pgvector). Operational details are in `README.md` and `docs/INCIDENTS.md`; read them before touching messaging, SQS or incidents.

## Commands

```bash
./mvnw test                                                    # tests (requires a running Docker: Testcontainers)
./mvnw --batch-mode --no-transfer-progress clean verify        # same command as the CI
./mvnw -Dtest=TicketServiceTest test                           # a single class
make up-local                                                  # full stack without AWS
make up                                                        # stack with the AWS override (docker-compose.aws.yaml)
make db-shell                                                  # psql in the container
```

## Stack

Java 21, Spring Boot 4.1.1 (Web MVC, Data JPA, Security + OAuth2 Resource Server/JWT), PostgreSQL 17 + pgvector, Flyway, RabbitMQ, AWS SDK v2 (SQS, S3, optional), Ollama, MapStruct, Lombok, Springdoc, JUnit 5 + Mockito + Testcontainers.

## Structure (`com.opspilot`)

- `controller` → `service` → `repository` → `model` (JPA entities)
- `dto/request`, `dto/response`, `dto/ai`: `record`s
- `mapper`: MapStruct
- `security`: `CurrentUser` (reads `sub`, `tenantId`, `roles` from the JWT); `security/ticket/TicketAuthorizationPolicy` centralizes ticket authorization
- `messaging`: outbox, RabbitMQ producers/consumers, `sqs/` (`TicketCreated` producer + consumer), `recovery/` (DLQ)
- `ai`: Ollama providers (analysis, embeddings, incident containment)
- `storage/s3`: attachments through presigned URLs
- `exception`: one exception per domain case; `exception/handler/GlobalExceptionHandler` maps them to `ProblemDetail`

## Conventions

- **Multi-tenancy is mandatory**: every data access filters by tenant (`findByIdAndTenantId`, etc.), with `tenantId` coming from `CurrentUser.getTenantId(jwt)`. Entities implement `TenantScoped`; use `validateSameTenant` when relating resources. Never trust a tenant coming from the request body.
- Ticket authorization goes through `TicketAuthorizationPolicy`, not through checks scattered across services.
- Entities are rich: `protected` no-args constructor, changes through domain methods (`assignTo`, `applySla`, ...), no public setters.
- New domain exception → register its mapping in `GlobalExceptionHandler`.
- Controllers: OpenAPI annotations (`@Operation`, `@ApiResponses` using `#/components/responses/...`), `@SecurityRequirement(name = "bearerAuth")`, routes under `/api/v1/...`.
- Schema only through Flyway (`src/main/resources/db/migration/V<n>__description.sql`); Hibernate only validates. Never edit a migration that was already applied; create the next version (latest: V43; V29–V37 do not exist).
- Every event published to the broker goes through the Transactional Outbox (`outbox_events`), stored in the same transaction: through `OutboxEventListener` (domain events with `BEFORE_COMMIT`) or `OutboxEventRepository.save` directly in the service. Never publish with `RabbitTemplate` from services or `AFTER_COMMIT` listeners. New event type → factory in `OutboxEvent`, conversion in `toMessage()` and routing key in `RabbitOutboxEventPublisher`. Consumers must be idempotent (at-least-once delivery).
- AWS features are conditional on properties (`OPSPILOT_AWS_SQS_ENABLED`, `OPSPILOT_AWS_S3_ENABLED`); the default local setup runs without AWS.
- Commits: Conventional Commits in English (`feat(sqs): ...`, `fix(api): ...`). Documentation (README/docs) in English.

## Tests

- Unit tests in `src/test/java/.../service` etc. with Mockito; integration tests with Testcontainers (`integration/PostgresTestConfiguration`, `RabbitTestContainer`).
- Ollama and AWS are always mocked; tests must not call real external services.
- `src/test/resources/application.properties` turns off the outbox scheduler (`app.outbox.scheduling-enabled=false`).

## Cautions

- `.env` holds local secrets and is ignored by Git; examples only in `.env.example` (no real credentials).
- JWT: HS256 with a stable secret in `OPSPILOT_JWT_SECRET` (`JwtConfig`/`JwtProperties`). Controllers read the principal as a `Jwt` through `CurrentUser`; there is no converter that loads the user from the database on each request.
- The incident SSE (`/api/v1/incidents/stream`) does an in-memory fan-out: it does not work across several replicas.
- Changes to SQS timeouts/lease have invariants validated at startup (see the SQS section of the README).
