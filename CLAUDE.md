# CLAUDE.md

API multi-tenant de suporte técnico (tickets, SLA, incidentes) com triagem por IA (Ollama + RAG com pgvector). Detalhes operacionais estão no `README.md` e em `docs/INCIDENTS.md`; leia-os antes de mexer em mensageria, SQS ou incidentes.

## Comandos

```bash
./mvnw test                                                    # testes (exige Docker ativo: Testcontainers)
./mvnw --batch-mode --no-transfer-progress clean verify        # mesmo comando do CI
./mvnw -Dtest=TicketServiceTest test                           # uma classe
make up-local                                                  # stack completa sem AWS
make up                                                        # stack com override AWS (docker-compose.aws.yaml)
make db-shell                                                  # psql no container
```

## Stack

Java 21, Spring Boot 4.1.1 (Web MVC, Data JPA, Security + OAuth2 Resource Server/JWT), PostgreSQL 17 + pgvector, Flyway, RabbitMQ, AWS SDK v2 (SQS, S3, opcionais), Ollama, MapStruct, Lombok, Springdoc, JUnit 5 + Mockito + Testcontainers.

## Estrutura (`com.opspilot`)

- `controller` → `service` → `repository` → `model` (entidades JPA)
- `dto/request`, `dto/response`, `dto/ai`: `record`s
- `mapper`: MapStruct
- `security`: `CurrentUser` (lê `sub`, `tenantId`, `roles` do JWT); `security/ticket/TicketAuthorizationPolicy` centraliza autorização de tickets
- `messaging`: outbox, producers/consumers RabbitMQ, `sqs/` (producer + consumer de `TicketCreated`), `recovery/` (DLQ)
- `ai`: providers Ollama (análise, embeddings, contenção de incidentes)
- `storage/s3`: anexos por URL pré-assinada
- `exception`: uma exceção por caso de domínio; `exception/handler/GlobalExceptionHandler` mapeia para `ProblemDetail`

## Convenções

- **Multi-tenancy é obrigatório**: todo acesso a dados filtra por tenant (`findByIdAndTenantId`, etc.), com `tenantId` vindo de `CurrentUser.getTenantId(jwt)`. Entidades implementam `TenantScoped`; use `validateSameTenant` ao relacionar recursos. Nunca confie em tenant vindo do corpo da requisição.
- Autorização de tickets passa por `TicketAuthorizationPolicy`, não por checagens espalhadas nos services.
- Entidades são ricas: construtor `protected` sem args, mutação por métodos de domínio (`assignTo`, `applySla`, ...), sem setters públicos.
- Nova exceção de domínio → registrar o mapeamento no `GlobalExceptionHandler`.
- Controllers: anotações OpenAPI (`@Operation`, `@ApiResponses` usando `#/components/responses/...`), `@SecurityRequirement(name = "bearerAuth")`, rotas em `/api/v1/...`.
- Schema só via Flyway (`src/main/resources/db/migration/V<n>__descricao.sql`); Hibernate apenas valida. Nunca edite migration já aplicada; crie a próxima versão (última: V42; V29–V37 não existem).
- Todo evento publicado no broker passa pelo Transactional Outbox (`outbox_events`), gravado na mesma transação: via `OutboxEventListener` (eventos de domínio com `BEFORE_COMMIT`) ou `OutboxEventRepository.save` direto no service. Nunca publique com `RabbitTemplate` a partir de services ou listeners `AFTER_COMMIT`. Novo tipo de evento → factory em `OutboxEvent`, conversão em `toMessage()` e routing key em `RabbitOutboxEventPublisher`. Consumers devem ser idempotentes (entrega pelo menos uma vez).
- Features AWS são condicionais por propriedade (`OPSPILOT_AWS_SQS_ENABLED`, `OPSPILOT_AWS_S3_ENABLED`); o fluxo padrão local roda sem AWS.
- Commits: Conventional Commits em inglês (`feat(sqs): ...`, `fix(api): ...`). Documentação (README/docs) em português.

## Testes

- Testes unitários em `src/test/java/.../service` etc. com Mockito; integração com Testcontainers (`integration/PostgresTestConfiguration`, `RabbitTestContainer`).
- Ollama e AWS são sempre mockados; testes não devem chamar serviços externos reais.
- `src/test/resources/application.properties` desliga o scheduler do outbox (`app.outbox.scheduling-enabled=false`).

## Cuidados

- `.env` contém segredos locais e é ignorado pelo Git; exemplos só em `.env.example` (sem credenciais reais).
- JWT: HS256 com segredo estável em `OPSPILOT_JWT_SECRET` (`JwtConfig`/`JwtProperties`). Controllers leem o principal como `Jwt` via `CurrentUser`; não há conversor que carregue o usuário do banco por requisição.
- O SSE de incidentes (`/api/v1/incidents/stream`) faz fan-out em memória: não funciona entre múltiplas réplicas.
- Mudanças em timeouts/lease do SQS têm invariantes validadas no startup (ver seção SQS do README).
