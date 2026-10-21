# OpsPilot API

[![Backend CI](https://github.com/nun-es/opspilot-api/actions/workflows/ci.yml/badge.svg)](https://github.com/nun-es/opspilot-api/actions/workflows/ci.yml)

## Visão geral

O OpsPilot é uma API para operação de suporte técnico em múltiplas organizações. O sistema centraliza usuários, equipes, serviços gerenciados, políticas de SLA e tickets, mantendo cada organização isolada por tenant.

O fluxo de tickets inclui histórico de alterações, comentários, atribuição, prazos de primeira resposta e resolução e triagem assistida por IA. A análise usa o Ollama e recupera soluções de tickets resolvidos semelhantes por busca vetorial no PostgreSQL com pgvector (RAG).

## Tecnologias

- Java 21;
- Spring Boot 4.1.1, Spring Web MVC, Spring Data JPA, Spring Security e OAuth2 Resource Server;
- Maven 3.9.16 por meio do Maven Wrapper;
- PostgreSQL 17 com pgvector;
- Flyway para versionamento do banco de dados;
- RabbitMQ 4 para processamento assíncrono;
- Ollama para geração de análises e embeddings;
- Springdoc OpenAPI para documentação da API;
- MapStruct e Lombok;
- JUnit 5, Mockito e Testcontainers;
- Docker e Docker Compose.

## Arquitetura

```mermaid
flowchart LR
    Client[Cliente HTTP] --> API[Spring Boot API]
    API --> DB[(PostgreSQL + pgvector)]
    API -->|eventos após commit| MQ[RabbitMQ]
    MQ --> AI[Consumidores de análise e embeddings]
    AI --> Ollama[Ollama]
    AI --> DB
    MQ --> Mail[Consumidor de convites por e-mail]
```

A API REST concentra autenticação, autorização e regras de negócio. Os dados de domínio possuem `tenant_id`, e as consultas usam o tenant presente no JWT para limitar o acesso à organização autenticada. O Flyway aplica as migrations na inicialização e o Hibernate valida o schema.

Ao criar um ticket, a aplicação publica um evento no RabbitMQ depois da confirmação da transação. Um consumidor consulta tickets resolvidos semelhantes com pgvector, envia o contexto ao Ollama e persiste a sugestão. Ao resolver um ticket, outro fluxo assíncrono gera e armazena seu embedding. Convites de usuários também são enviados por uma fila dedicada.

## Funcionalidades

- criação de organização com o primeiro usuário administrador;
- autenticação stateless com JWT e autorização por papéis (`ADMIN`, `MANAGER`, `AGENT` e `CUSTOMER`);
- convite e ativação de usuários por token;
- isolamento multi-tenant de usuários, equipes, serviços, SLAs e tickets;
- gerenciamento de equipes, membros e serviços gerenciados;
- criação, consulta e atualização de tickets, com atribuição a usuário ou equipe;
- comentários e histórico cronológico de alterações do ticket;
- políticas de SLA por serviço e prioridade, com prazos de primeira resposta e resolução;
- análise assíncrona de tickets pelo Ollama, com sugestão de prioridade, tipo, equipe e ações;
- revisão das sugestões de IA, com aceite ou rejeição;
- RAG com até cinco tickets resolvidos semelhantes, filtrados por tenant e similaridade vetorial;
- filas de retry e dead letter para falhas no processamento de IA e embeddings.

## Pré-requisitos

Para executar toda a aplicação com containers:

- Docker Engine com o plugin Docker Compose.

Para executar a API ou o build localmente:

- JDK 21;
- Docker Engine ativo para PostgreSQL, RabbitMQ, Ollama e para os testes de integração;
- Git, para obter o projeto.

Não é necessário instalar Maven: o repositório inclui `mvnw` e fixa o Maven 3.9.16.

## Configuração do ambiente

Crie o arquivo local de configuração a partir do exemplo:

```bash
cp .env.example .env
```

O Docker Compose lê o `.env` automaticamente. Os valores versionados em `.env.example` são apenas exemplos locais e não são credenciais reais. Antes de usar outro ambiente, troque as senhas e informe uma conta SMTP válida caso queira enviar convites por e-mail.

| Variável | Uso | Exemplo local |
| --- | --- | --- |
| `POSTGRES_DB` | Nome do banco | `opspilot` |
| `POSTGRES_USER` | Usuário do PostgreSQL | `opspilot` |
| `POSTGRES_PASSWORD` | Senha do PostgreSQL | `change-me-local-only` |
| `RABBIT_USER` | Usuário do RabbitMQ | `opspilot` |
| `RABBIT_PASS` | Senha do RabbitMQ | `change-me-local-only` |
| `MAIL_USERNAME` | Usuário e remetente SMTP | `dev@example.com` |
| `MAIL_PASSWORD` | Senha da conta SMTP | `not-a-real-password` |
| `APP_FRONTEND_URL` | URL usada nos links de ativação | `http://localhost:3000` |
| `OLLAMA_BASE_URL` | URL do Ollama vista pela API no Compose | `http://ollama:11434` |
| `OLLAMA_MODEL` | Modelo de análise de tickets | `qwen2.5:3b` |
| `OLLAMA_EMBEDDING_MODEL` | Modelo de embeddings de 768 dimensões | `nomic-embed-text` |
| `RAG_MIN_SIMILARITY` | Similaridade mínima entre `0` e `1` | `0.75` |

O `.env` está ignorado pelo Git. Não armazene tokens, senhas reais ou outros segredos no `.env.example`.

## Executando com Docker Compose

Com o `.env` configurado, construa e inicie a API e suas dependências:

```bash
docker compose up --build -d
docker compose ps
```

Na primeira execução, o serviço `ollama-init` baixa os modelos definidos no `.env`; esse processo pode levar alguns minutos. Acompanhe a inicialização com:

```bash
docker compose logs -f ollama-init app
```

Serviços expostos:

| Serviço | Endereço |
| --- | --- |
| API | `http://localhost:8080` |
| PostgreSQL | `localhost:5432` |
| RabbitMQ | `localhost:5672` |
| RabbitMQ Management | `http://localhost:15672` |
| Ollama | `http://localhost:11434` |

Para parar os containers mantendo os volumes:

```bash
docker compose down
```

Para remover também os dados locais do PostgreSQL e os modelos do Ollama:

```bash
docker compose down -v
```

Esse último comando apaga os volumes de desenvolvimento.

## Executando localmente

É possível executar somente a API na JVM local e manter a infraestrutura no Docker:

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

O Flyway cria e atualiza o schema automaticamente. Para aguardar o download dos modelos antes de testar a análise de IA, use `docker compose logs -f ollama-init`.

## Testes e compilação

A suíte usa Testcontainers para iniciar PostgreSQL com pgvector e RabbitMQ. Por isso, o Docker deve estar ativo. As chamadas ao Ollama são simuladas nos testes e nenhum modelo de IA é baixado.

Executar os testes:

```bash
./mvnw test
```

Executar a mesma verificação usada pelo CI, incluindo limpeza, compilação, testes e empacotamento:

```bash
./mvnw --batch-mode --no-transfer-progress clean verify
```

Gerar o pacote sem executar os testes:

```bash
./mvnw -DskipTests package
```

O artefato é gerado em `target/opspilot-api-0.0.1-SNAPSHOT.jar`.

## Documentação da API

Com a aplicação em execução, a interface Swagger UI fica disponível em:

- `http://localhost:8080/swagger-ui.html`

O documento OpenAPI em JSON pode ser consultado em:

- `http://localhost:8080/v3/api-docs`

Os endpoints públicos permitem criar uma organização, autenticar e ativar uma conta. Para os demais endpoints, obtenha o JWT em `POST /api/v1/auth/login` e use `Authorization: Bearer <token>` ou o botão **Authorize** no Swagger UI.

O perfil da conta autenticada é consultado em `GET /api/v1/auth/me`. O usuário pode alterar apenas seu nome em `PATCH /api/v1/users/me` e trocar a própria senha em `POST /api/v1/users/me/change-password`, informando a senha atual. Após trocar a senha, o frontend encerra a sessão e solicita novo login. Como os JWTs são stateless e não há revogação nesta etapa, tokens emitidos anteriormente podem continuar válidos até sua expiração.

## Integração contínua

O workflow **Backend CI** é executado em pushes para `main` e em pull requests destinados a `main`. Em um runner Ubuntu, ele:

1. configura o JDK 21 Temurin;
2. restaura o cache de dependências do Maven;
3. executa `clean verify` com o Maven Wrapper;
4. compila, executa todos os testes e empacota a aplicação.

Os testes de integração usam o Docker disponível no runner do GitHub Actions para criar seus próprios containers. O workflow não usa credenciais privadas nem baixa modelos do Ollama.
