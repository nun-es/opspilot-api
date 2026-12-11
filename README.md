# OpsPilot API

[![Backend CI](https://github.com/nun-es/opspilot-api/actions/workflows/ci.yml/badge.svg)](https://github.com/nun-es/opspilot-api/actions/workflows/ci.yml)

## Visão geral

O OpsPilot é uma API para operação de suporte técnico em múltiplas organizações. O sistema centraliza usuários, equipes, serviços gerenciados, políticas de SLA e tickets, mantendo cada organização isolada por tenant.

O fluxo de tickets inclui histórico de alterações, comentários, atribuição, prazos de primeira resposta e resolução e triagem assistida por IA. A análise usa o Ollama e recupera soluções de tickets resolvidos semelhantes por busca vetorial no PostgreSQL com pgvector (RAG).

## Tecnologias

- Java 21;
- Spring Boot 4.1.1, Spring Web MVC, Spring Data JPA, Spring Security e OAuth2 Resource Server;
- Spring Boot Actuator para probes de liveness e readiness;
- Maven 3.9.16 por meio do Maven Wrapper;
- PostgreSQL 17 com pgvector;
- Flyway para versionamento do banco de dados;
- RabbitMQ 4 e Amazon SQS opcional para processamento assíncrono;
- Ollama para geração de análises e embeddings;
- Springdoc OpenAPI para documentação da API;
- MapStruct e Lombok;
- JUnit 5, Mockito e Testcontainers;
- Docker e Docker Compose.

## Arquitetura

Os diagramas seguem a ideia do [C4 Model](https://c4model.com/), do geral para o detalhe. Aqui estão o contexto e os containers. Os componentes internos, os fluxos principais (criação de ticket com IA e RAG, embedding de soluções, correlação de incidentes com SSE) e o modelo de dados estão em [docs/architecture.md](docs/architecture.md).

Legenda: azul = componente interno; cinza tracejado = sistema externo; cilindro verde = banco ou armazenamento; hexágono laranja = broker ou fila. As setas indicam quem inicia a comunicação, e o rótulo diz o protocolo.

### Contexto

```mermaid
flowchart LR
    usuarios["Usuários<br/>ADMIN, MANAGER, AGENT, CUSTOMER"]:::external
    frontend["opspilot-front<br/>(React + Vite)"]:::external
    opspilot["Sistema OpsPilot<br/>opspilot-api, PostgreSQL,<br/>RabbitMQ e Ollama"]:::internal
    smtp["Servidor SMTP<br/>MAIL_HOST"]:::external
    sqs{{"Amazon SQS<br/>(opcional)"}}:::queue
    s3[("Amazon S3<br/>(opcional)")]:::db

    usuarios -->|"HTTPS"| frontend
    frontend -->|"HTTP/REST + JWT, SSE"| opspilot
    frontend -->|"HTTPS (URL pré-assinada)"| s3
    opspilot -->|"SMTP"| smtp
    smtp -->|"e-mail de convite e alerta de SLA"| usuarios
    opspilot -->|"AWS SDK (HTTPS)"| sqs
    opspilot -->|"AWS SDK (HTTPS)"| s3

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- **Usuários:** cada organização (tenant) tem administradores, gestores, agentes e clientes. Todo acesso é limitado ao tenant do JWT.
- **Web frontend:** consome a API e recebe os links dos e-mails (`APP_FRONTEND_URL`). Não faz parte deste repositório: o código está em [nun-es/opspilot-front](https://github.com/nun-es/opspilot-front).
- **Amazon SQS e Amazon S3:** opcionais. O SQS pode transportar `TicketCreated`, e o S3 guarda anexos de tickets. O fluxo local padrão roda sem AWS.

### Containers

```mermaid
flowchart LR
    frontend["opspilot-front<br/>(React + Vite)"]:::external
    smtp["Servidor SMTP<br/>MAIL_HOST"]:::external

    subgraph compose["docker-compose.yaml"]
        api["opspilot-api<br/>Spring Boot: REST, consumers e schedulers"]:::internal
        postgres[("postgres<br/>PostgreSQL 17 + pgvector")]:::db
        rabbitmq{{"rabbitmq<br/>exchange opspilot.events"}}:::queue
        ollama["ollama<br/>qwen2.5:3b e nomic-embed-text"]:::internal
        ollamaInit["ollama-init<br/>baixa os modelos"]:::internal
        backup["postgres-backup<br/>profile backup"]:::internal
    end

    subgraph aws["AWS (docker-compose.aws.yaml)"]
        sqs{{"Amazon SQS<br/>fila Standard de TicketCreated"}}:::queue
        sqsDlq{{"Amazon SQS DLQ<br/>provisionada fora da aplicação"}}:::queue
        s3[("Amazon S3<br/>anexos de tickets")]:::db
    end

    frontend -->|"HTTP/REST + JWT, SSE"| api
    frontend -->|"HTTPS PUT/GET (URL pré-assinada)"| s3
    api -->|"JDBC"| postgres
    api -->|"AMQP (publica e consome)"| rabbitmq
    api -->|"HTTP /api/generate, /api/embed"| ollama
    api -->|"SQS SendMessage, ReceiveMessage"| sqs
    sqs -->|"RedrivePolicy (maxReceiveCount)"| sqsDlq
    api -->|"S3 presign, HeadObject"| s3
    api -->|"SMTP (STARTTLS)"| smtp
    ollamaInit -->|"HTTP (pull dos modelos)"| ollama
    backup -->|"pg_dump"| postgres

    classDef internal fill:#dbeafe,stroke:#1d4ed8,color:#0f172a
    classDef external fill:#f1f5f9,stroke:#64748b,color:#0f172a,stroke-dasharray:5 3
    classDef db fill:#dcfce7,stroke:#15803d,color:#0f172a
    classDef queue fill:#ffedd5,stroke:#c2410c,color:#0f172a
```

- **opspilot-api:** um único processo Spring Boot. Além da API REST, ele roda os consumers do RabbitMQ e do SQS e os jobs agendados (Outbox, limpeza do Outbox, monitoramento e publicação de alertas de SLA). Não há workers separados.
- **postgres:** dados de domínio, embeddings (pgvector) e as tabelas de Outbox. O schema é versionado pelo Flyway.
- **rabbitmq:** transporte padrão dos eventos assíncronos, com DLQs. As filas estão em [docs/architecture.md](docs/architecture.md#filas-consumers-e-dlqs).
- **ollama:** gera as análises de IA e os embeddings. O `ollama-init` baixa os modelos antes de a API subir.
- **postgres-backup:** job sob demanda, descrito em [Backup e restauração do PostgreSQL](#backup-e-restauração-do-postgresql).

### Visão geral do funcionamento

A API REST concentra autenticação, autorização e regras de negócio. Os dados de domínio possuem `tenant_id`, e as consultas usam o tenant presente no JWT para limitar o acesso à organização autenticada. O Flyway aplica as migrations na inicialização e o Hibernate valida o schema.

Todo evento assíncrono é gravado na tabela `outbox_events` na mesma transação da mudança que o gerou (Transactional Outbox): ticket criado, ticket resolvido, pedido de correlação de incidentes e convite de usuário. Assim, um evento só existe se a mudança foi confirmada no banco, e nenhum se perde se o broker estiver fora: ele fica pendente até ser publicado. Publicar um desses eventos fora de uma transação gera erro, em vez de descartá-lo em silêncio. O token de convite fica no Outbox apenas até a publicação e é removido em seguida, pois o banco guarda só o hash. Alertas de SLA usam o mesmo padrão com a própria tabela `ticket_sla_alerts`. Cada evento registra seu destino: RabbitMQ por padrão ou SQS para `TicketCreated`. Alterar o provider não redireciona eventos antigos. O publicador bloqueia lotes pendentes com `SKIP LOCKED`, aguarda a confirmação do RabbitMQ ou a aceitação de `SendMessage` pelo SQS e repete falhas com backoff exponencial. A entrega é pelo menos uma vez: o identificador estável do Outbox segue no `messageId` do RabbitMQ ou no atributo `eventId` do SQS. Os consumidores toleram reentrega: análise de IA, embeddings e correlação são idempotentes por ticket e tenant; um convite reentregue pode gerar um e-mail duplicado. O consumidor consulta tickets resolvidos semelhantes com pgvector, envia o contexto ao Ollama e persiste a sugestão. Ao resolver um ticket, outro fluxo assíncrono gera e armazena seu embedding. Convites de usuários também são enviados por uma fila dedicada.

## Amazon SQS: publicação e consumo

Somente `TicketCreated` pode usar SQS. Embeddings de resolução, correlação de incidentes, alertas de SLA e convites continuam no RabbitMQ; ele ainda é necessário para a aplicação completa. Os dois transportes reutilizam o mesmo serviço de análise, sem duplicar regras de negócio. São suportadas filas **Standard**, com URL regional HTTPS (`https://sqs.<região>.amazonaws.com/<conta>/<fila>`; domínio `.amazonaws.com.cn` na China), não FIFO.

### Producer e Consumer independentes

| Configuração | Padrão | Efeito |
| --- | --- | --- |
| `OPSPILOT_TICKET_CREATED_PROVIDER` | `rabbitmq` | Destino de novos eventos do Outbox: `rabbitmq` ou `sqs` |
| `OPSPILOT_AWS_SQS_ENABLED` | `false` | Cria cliente AWS e Producer SQS |
| `AWS_REGION` | `us-east-1` | Região do cliente, correspondente à URL |
| `OPSPILOT_AWS_SQS_QUEUE_URL` | vazio | URL da fila principal existente |
| `OPSPILOT_AWS_SQS_CONSUMER_ENABLED` | `false` | Habilita consumo e validação obrigatória da DLQ |
| `OPSPILOT_AWS_SQS_VERIFY_ON_STARTUP` | `false` | Diagnóstico adicional de atributos da fila |
| `OPSPILOT_AWS_SQS_DLQ_MAX_RECEIVE_COUNT` | `5` | Deve coincidir com `RedrivePolicy.maxReceiveCount` |
| `OPSPILOT_AWS_SQS_CONSUMER_WAIT_TIME` | `20s` | Long polling |
| `OPSPILOT_AWS_SQS_VISIBILITY_TIMEOUT` | `120s` | Invisibilidade por recebimento/renovação |
| `OPSPILOT_AWS_SQS_VISIBILITY_EXTENSION_INTERVAL` | `60s` | Intervalo das renovações |
| `OPSPILOT_AWS_SQS_MAX_PROCESSING_DURATION` | `5m` | Orçamento de renovação e confirmação |
| `AI_PROCESSING_LEASE_DURATION` | `6m` | Reserva de processamento no PostgreSQL |

Selecionar `sqs` exige integração habilitada, Producer disponível e URL válida já na inicialização, mesmo com Consumer desligado. Essa validação do Producer é local: não testa credenciais nem autorização por envio. Erros posteriores de rede, credenciais ou autorização permanecem sujeitos ao retry do Outbox.

O Consumer pode ficar desligado temporariamente (`OPSPILOT_AWS_SQS_CONSUMER_ENABLED=false`) sem parar a publicação. Também pode ficar ligado com provider `rabbitmq` para drenar mensagens antigas. Desabilitar toda a integração exige provider `rabbitmq`, Consumer desligado e `OPSPILOT_AWS_SQS_ENABLED=false`. Eventos SQS já pendentes no Outbox exigem que a integração continue disponível até sua publicação; eles não são redirecionados automaticamente.

### Idempotência, lease e visibility

O Consumer usa long polling, concorrência de uma mensagem por instância e valida corpo JSON e atributos `eventId`, `eventType`, `tenantId` e `aggregateId`. Exclui a mensagem apenas após persistir a análise e verificar o orçamento de visibilidade. Uma entrega repetida de análise concluída não chama a IA novamente.

A preparação usa bloqueios PostgreSQL e grava um token exclusivo com lease de seis minutos. Conclusão, liberação e falha do proprietário respeitam o token atual. Uma decisão terminal por esgotamento de tentativas nunca remove o claim ativo de outro worker. Claims expirados podem ser assumidos com um novo token; o worker antigo perde o direito de alterar o trabalho.

A invisibilidade de 120 segundos é renovada a cada 60 segundos enquanto houver orçamento de cinco minutos. A lease de seis minutos fornece uma margem adicional para persistência e recuperação. A inicialização exige `processing lease > max processing duration`, `extension interval + 10s < visibility timeout` e `(maxReceiveCount - 1) × visibility timeout > processing lease`, para permitir uma tentativa após expirar uma reserva abandonada. Tempos enviados ao SQS usam segundos inteiros.

O orçamento de cinco minutos não interrompe à força consultas ou chamadas de IA: ao excedê-lo, a mensagem não é confirmada e a renovação termina. Uma operação externa já iniciada pode continuar. Ajuste também os timeouts do Ollama e do banco se mudar esses limites.

### Timeouts e retries

Há um único cliente SQS e um pool HTTP compartilhado. Os limites abaixo são definidos em `SqsTimeouts`; o SDK usa no máximo três tentativas por chamada, sempre subordinadas ao orçamento total. O timeout HTTP de conexão e de aquisição do pool é de 2s; o de socket é de 25s, suficiente para long polling de 20s. Para operações curtas, o limite de tentativa de API interrompe a chamada antes do timeout de socket.

| Operação | Por tentativa | Total, incluindo retries |
| --- | --- | --- |
| `SendMessage` | 5s | 15s |
| `ReceiveMessage` | 25s | 55s |
| `DeleteMessage` | 5s | 15s |
| `ChangeMessageVisibility` | 3s | 10s |
| `GetQueueAttributes` | 5s | 15s |

O timeout de publicação limita cada envio dentro da transação Outbox, não o lote completo. Uma falha de publicação agenda novo envio com backoff. Falhas de polling usam backoff de 1s até 30s. Falhas de processamento mantêm a mensagem na fila para nova entrega após a visibilidade expirar; o retry de processamento e a DLQ são controlados pelo SQS.

### DLQ e reconciliação

Antes de iniciar o polling, o Consumer consulta somente `GetQueueAttributes(RedrivePolicy)` na fila principal. A política precisa conter `maxReceiveCount` igual ao da aplicação e `deadLetterTargetArn` válido, de uma fila Standard distinta na mesma conta e região. Política ausente, inválida, incompatível ou inacessível impede a inicialização com erro claro, mesmo com `VERIFY_ON_STARTUP=false`. A aplicação não cria nem altera filas ou políticas IAM. A permissão de leitura é `sqs:GetQueueAttributes` na fila principal, já usada pelo diagnóstico; não é necessário ler ou consumir a DLQ para essa validação.

A verificação sintática do ARN não comprova a existência, retenção nem permissões da DLQ de destino. Essas propriedades pertencem ao provisionamento da infraestrutura. Mudanças feitas na AWS após a inicialização também exigem revalidação/reinício.

Na última falha de processamento, a aplicação tenta marcar a análise como `FAILED`, preservando análises concluídas e claims ativos. Há uma fronteira não transacional entre PostgreSQL e SQS: queda do processo, indisponibilidade do banco na última entrega, mensagem inválida, esgotamento de recebimentos durante um claim ativo ou alteração posterior da política podem deixar uma mensagem na DLQ com análise `PENDING` (ou sem análise). Não existe reconciliador automático nesta etapa. Inspecione DLQ e logs, consulte o estado por ticket/tenant, aguarde a expiração de claims ativos e faça reconciliação ou redrive supervisionado. Nunca remova um claim válido para forçar a reconciliação.

A entrega pelo menos uma vez também permite publicação duplicada após timeout de envio ou queda antes do commit do Outbox, e reentrega após sucesso no banco seguido de falha no `DeleteMessage`. Tokens e idempotência protegem a persistência, mas não prometem execução única da chamada externa ao modelo.

### Desenvolvimento local

O fluxo local padrão continua sem AWS: configure `.env` a partir de `.env.example` e execute `docker compose up --build -d`. Para usar SQS, a fila principal e a DLQ devem existir previamente; configure a política fora da aplicação. Informe a URL real e os caminhos locais de configuração/cache AWS no `.env`, sem versionar credenciais. O SDK utiliza a cadeia padrão de credenciais (perfil local, identidade de workload ou role, conforme o ambiente).

Para executar com o override AWS, configure no `.env`:

```dotenv
OPSPILOT_TICKET_CREATED_PROVIDER=sqs
OPSPILOT_AWS_SQS_CONSUMER_ENABLED=true
OPSPILOT_AWS_SQS_DLQ_MAX_RECEIVE_COUNT=5
AWS_PROFILE=opspilot
AWS_REGION=us-east-1
# Informe OPSPILOT_AWS_SQS_QUEUE_URL e os caminhos AWS locais existentes.
```

```bash
docker compose -f docker-compose.yaml -f docker-compose.aws.yaml up --build -d
```

O override habilita o cliente SQS e monta configuração/cache AWS externos ao repositório. Para execução direta na JVM, carregue seu ambiente e defina também `OPSPILOT_AWS_SQS_ENABLED=true` antes de `./mvnw spring-boot:run`. Essa execução com Consumer habilitado consulta a AWS no startup; os testes automatizados usam mocks ou HTTP em loopback e não fazem chamadas reais à AWS.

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
- filas de retry e dead letter para falhas no processamento de IA, embeddings, correlação de incidentes, alertas de SLA e convites.

### Copiloto de Contenção de Incidentes

`GET /api/v1/incidents/{id}/containment` retorna indicadores e prioridades calculados a partir dos tickets visíveis ao usuário. Os estados de SLA usam os vencimentos e horários de aviso já gravados nos tickets, os mesmos utilizados pelo monitoramento. O endpoint não chama o modelo de IA.

`POST /api/v1/incidents/{id}/containment/recommendations` solicita até três ações de investigação. A busca histórica reutiliza o RAG de soluções resolvidas e filtra os resultados pelo acesso do usuário antes de enviá-los ao modelo. IDs de evidências retornados pela IA são validados contra esse conjunto. O resultado fica armazenado por usuário e incidente, é reaproveitado enquanto o contexto não muda e expira após 30 minutos. Falhas do provedor retornam o resumo operacional com `analysisStatus=UNAVAILABLE`.

Ambos os endpoints exigem `ADMIN`, `MANAGER` ou `AGENT` e preservam a visibilidade por tenant e por ticket. As recomendações são informativas; nenhuma ação é executada automaticamente.

## Limitações conhecidas

Estas limitações são decisões desta versão, não esquecimentos. Cada item diz o impacto e como lidar com ele.

- **O tempo real de incidentes (SSE) funciona com uma réplica só.** O `IncidentRealtimeService` guarda as conexões em memória. Com várias instâncias da API, o cliente só recebe os eventos gerados na instância em que está conectado. Para escalar, seria preciso distribuir esses eventos entre as réplicas, por exemplo pelo RabbitMQ. Como o evento não carrega dados, o cliente também pode recarregar a lista pela API REST.
- **O reprocessamento das DLQs é manual.** Nenhum componente consome as DLQs do RabbitMQ (`*.dlq`) nem a DLQ do SQS. As mensagens ficam guardadas até alguém analisar e reenviar: no RabbitMQ, pela interface de gerenciamento (`http://localhost:15672`) com uma ferramenta como o plugin Shovel; no SQS, pelo redrive da AWS. O caso do SQS está detalhado em [DLQ e reconciliação](#dlq-e-reconciliação).
- **Um convite pode chegar duplicado.** A entrega é pelo menos uma vez. Se o SMTP aceitar o e-mail e a confirmação da mensagem se perder, o convite é reenviado. Os dois e-mails têm o mesmo link de ativação.
- **A chamada ao modelo de IA pode se repetir.** A idempotência protege os dados no banco, mas, em alguns cenários de falha, uma reentrega chama o Ollama de novo para o mesmo ticket. Os cenários estão em [DLQ e reconciliação](#dlq-e-reconciliação).
- **`TicketCreated` trata falhas de formas diferentes no RabbitMQ e no SQS.** No RabbitMQ, a aplicação tenta 3 vezes, com backoff de 1s a 5s, e esses valores são fixos no código. No SQS, quem controla é a AWS: a mensagem volta depois do visibility timeout e vai para a DLQ após `OPSPILOT_AWS_SQS_DLQ_MAX_RECEIVE_COUNT` recebimentos (padrão `5`). Trocar de transporte muda quantas vezes a análise é tentada e quanto tempo ela leva para chegar à DLQ.
- **Uma mensagem em retry segura a fila durante o backoff.** O retry dos consumers do RabbitMQ roda na própria thread do listener, e cada fila tem um consumer por instância. Enquanto uma mensagem espera a próxima tentativa (alguns segundos com os valores padrão), as outras mensagens da mesma fila aguardam.
- **Tokens JWT não podem ser revogados.** Os tokens são stateless e valem até expirar (`OPSPILOT_JWT_TTL`, padrão `1h`). Trocar a senha não invalida os tokens já emitidos. Para invalidar todos de uma vez, troque o `OPSPILOT_JWT_SECRET`; isso desconecta todos os usuários.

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
| `OUTBOX_PUBLISH_INTERVAL_MS` | Intervalo do publicador de eventos pendentes | `1000` |
| `OUTBOX_BATCH_SIZE` | Quantidade máxima de eventos por lote | `100` |
| `OUTBOX_PUBLISHER_CONFIRM_TIMEOUT` | Espera máxima pela confirmação do RabbitMQ | `5s` |
| `OUTBOX_CLEANUP_RETENTION` | Por quanto tempo eventos já publicados ficam no Outbox antes de serem apagados (pendentes nunca são apagados) | `7d` |
| `OUTBOX_CLEANUP_INTERVAL_MS` | Intervalo da limpeza de eventos publicados | `3600000` |
| `OUTBOX_CLEANUP_BATCH_SIZE` | Eventos apagados por transação na limpeza | `1000` |
| `MAIL_HOST` | Servidor SMTP | `smtp.gmail.com` |
| `MAIL_PORT` | Porta SMTP (STARTTLS) | `587` |
| `MAIL_USERNAME` | Usuário e remetente SMTP | `dev@example.com` |
| `MAIL_PASSWORD` | Senha da conta SMTP | `not-a-real-password` |
| `APP_FRONTEND_URL` | URL usada nos links de ativação | `http://localhost:3000` |
| `OLLAMA_BASE_URL` | URL do Ollama vista pela API no Compose | `http://ollama:11434` |
| `OLLAMA_MODEL` | Modelo de análise de tickets | `qwen2.5:3b` |
| `OLLAMA_EMBEDDING_MODEL` | Modelo de embeddings de 768 dimensões | `nomic-embed-text` |
| `RAG_MIN_SIMILARITY` | Similaridade mínima entre `0` e `1` | `0.75` |
| `BACKUP_RETENTION_DAYS` | Dias de retenção dos dumps gerados pelo serviço de backup | `14` |
| `OPSPILOT_AWS_S3_ENABLED` | Habilita os anexos de tickets (upload por URL pré-assinada no S3). Com `false`, os endpoints `/api/v1/tickets/{ticketId}/attachments` não existem e `GET /api/v1/features` informa `ticketAttachmentsEnabled: false` | `false` |
| `OPSPILOT_JWT_SECRET` | Segredo de assinatura dos tokens JWT (HS256, mínimo de 32 caracteres) | `change-me-local-only-jwt-secret-0123456789` |
| `OPSPILOT_JWT_TTL` | Validade dos tokens de acesso | `1h` |
| `OPSPILOT_AWS_S3_BUCKET` | Bucket S3 dos anexos; obrigatório quando `OPSPILOT_AWS_S3_ENABLED=true` | vazio |

O `.env` está ignorado pelo Git. Não armazene tokens, senhas reais ou outros segredos no `.env.example`.

Os tokens JWT são assinados com HS256 usando `OPSPILOT_JWT_SECRET`. Como o segredo vem da configuração, os tokens continuam válidos após reinicializações e entre réplicas. A API não inicia se o segredo estiver ausente ou tiver menos de 32 bytes. Em produção, use um valor aleatório (por exemplo, `openssl rand -base64 48`); trocá-lo invalida todos os tokens já emitidos. Na validação são verificados assinatura, expiração e o claim `iss` (`OPSPILOT_JWT_ISSUER`, padrão `opspilot`).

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

O container da API só é considerado saudável quando o probe de readiness confirma a aplicação, o PostgreSQL e o RabbitMQ. Consulte o estado com `docker compose ps`.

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

## Health checks

O Actuator expõe somente informações de saúde e nunca inclui detalhes internos na resposta anônima:

```bash
curl --fail http://localhost:8080/actuator/health/liveness
curl --fail http://localhost:8080/actuator/health/readiness
```

- **Liveness** responde se o processo Spring está funcionando e não depende de PostgreSQL, RabbitMQ, SMTP ou Ollama.
- **Readiness** responde `UP` somente quando a aplicação está pronta e as verificações de PostgreSQL e RabbitMQ estão saudáveis. Em indisponibilidade, responde HTTP 503.

Somente `/actuator/health/liveness` e `/actuator/health/readiness` são públicos. O endpoint agregado `/actuator/health` continua protegido por autenticação. SMTP e Ollama não fazem parte de readiness porque não são necessários para aceitar todas as requisições síncronas da API.

## Backup e restauração do PostgreSQL

Os scripts em `scripts/` usam o formato customizado do PostgreSQL, permissões restritas e autenticação via ambiente, arquivo `.pgpass` ou service file. A senha não deve ser passada na linha de comando nem gravada em logs.

### Gerar um backup

Com a infraestrutura do Compose ativa, execute o serviço sob demanda (o profile `backup` não inicia automaticamente):

```bash
docker compose --profile backup run --rm postgres-backup
```

O dump validado é salvo em `backups/opspilot_<data-hora-UTC>.dump`. O script grava primeiro um `.partial`, valida o catálogo com `pg_restore --list` e só então faz o rename atômico. Arquivos incompletos são removidos e nunca recebem a extensão final. A retenção considera apenas dumps válidos do banco e usa `BACKUP_RETENTION_DAYS`.

Também é possível usar as ferramentas PostgreSQL instaladas no host:

```bash
PGHOST=localhost \
PGPORT=5432 \
PGDATABASE=opspilot \
PGUSER=opspilot \
BACKUP_DIR="$PWD/backups" \
BACKUP_RETENTION_DAYS=14 \
./scripts/backup-postgres.sh
```

Configure a senha em `~/.pgpass` com permissão `0600` ou forneça `PGPASSWORD` somente no ambiente do processo. Use uma versão de `pg_dump` compatível com o servidor PostgreSQL 17; o container de backup já garante essa compatibilidade.

### Restaurar sem sobrescrever dados

O restore recusa bancos com tabelas existentes, valida a disponibilidade do pgvector e não usa `--clean` nem `--create`. Crie deliberadamente um banco vazio com outro nome:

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

Sem `RESTORE_CONFIRMATION`, o script exige que a frase `RESTORE <banco>` seja digitada interativamente. Se o banco já possuir objetos, a operação é abortada antes do `pg_restore`.

### Validar um backup isoladamente

O comando abaixo cria um banco temporário com nome aleatório, restaura o arquivo em uma única transação, verifica tabelas e pgvector e remove somente esse banco temporário. `--yes` é obrigatório para autorizar esse ciclo isolado:

```bash
docker compose --profile backup run --rm postgres-backup \
  /scripts/validate-postgres-backup.sh /backups/opspilot_YYYYMMDDTHHMMSSZ.dump --yes
```

O arquivo `scripts/backup.cron.example` contém um exemplo desativado de agendamento. Copie-o conscientemente para o crontab do usuário de backup e ajuste caminhos e autenticação; ele não é ativado pelo projeto.

Backups locais não substituem cópias criptografadas em armazenamento externo, testes periódicos de recuperação, monitoramento das execuções e uma política de disaster recovery com RPO/RTO definidos.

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

## Testes end-to-end e demonstração local

Os testes Playwright ficam no repositório `opspilot-front`. Para os cenários integrados, suba PostgreSQL e RabbitMQ e execute a API sem iniciar consumidores assíncronos; isso evita depender do Ollama e mantém autenticação, autorização, tickets e isolamento de tenants reais:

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

Em outro terminal, siga a seção E2E do README do frontend. Cada teste integrado cria sua própria organização e dados, sem usar contas reais. O workflow manual **End-to-end tests** do frontend aceita o branch, tag ou commit do backend a validar.

Para uma demonstração completa, execute `docker compose up --build -d`, aguarde API e modelos ficarem saudáveis e inicie o frontend com `npm run dev`. Crie uma organização inicial pelo Swagger em `POST /api/v1/organizations`, autentique-se pela tela `/login` e então cadastre serviço, política de SLA e tickets pela interface. Essa sequência usa somente dados locais descartáveis; `docker compose down` preserva os volumes.
