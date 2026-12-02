# Digital Bank API

[![CI](https://github.com/MurilloAraujo9mm/digital-bank-api/actions/workflows/ci.yml/badge.svg)](https://github.com/MurilloAraujo9mm/digital-bank-api/actions/workflows/ci.yml)

API REST de um banco digital simplificado: abertura de contas, transferência entre contas, extrato e notificação dos dois clientes depois de cada transferência. Meu foco foi manter o saldo correto sob muitas requisições simultâneas, permitir que o cliente repita uma requisição sem mover o dinheiro duas vezes e não perder notificações quando algo falha no meio do caminho.

## Stack

- Java 21 e Spring Boot 4.2 (Web MVC, Data JPA, Validation, Actuator, Spring for Apache Kafka)
- PostgreSQL 17 com migrations no Flyway
- Apache Kafka 4.4 em modo KRaft
- springdoc-openapi (Swagger UI)
- JUnit 6, Mockito, AssertJ, Testcontainers e Awaitility nos testes, JaCoCo para cobertura
- Docker (build multi-stage), Docker Compose e nginx como load balancer
- GitHub Actions

## Arquitetura

```mermaid
flowchart LR
    C[Cliente] --> LB[nginx]
    LB --> A1[API réplica 1]
    LB --> A2[API réplica N]

    subgraph API [Spring Boot]
        A1
        A2
    end

    API -- "transação: saldos, transfer, movements, outbox_events" --> DB[(PostgreSQL)]
    DB -- "OutboxRelay lê pendentes" --> API
    API -- "publica" --> T[[transfers.completed]]

    subgraph K [Kafka]
        T
        DLT[[transfers.completed-dlt]]
    end

    T -- "grupo notification-service" --> L[TransferCompletedListener]
    L --> N[NotificationService]
    N --> LOG[LogNotificationClient]
    L -. "falha após as tentativas" .-> DLT
```

A aplicação é um serviço Spring Boot sem estado, organizado em camadas (`controller`, `service`, `repository`, `entity`, `dto`, `exception`, `config`, `messaging` e `client`). No Docker Compose rodam duas réplicas atrás de um nginx, e toda a coordenação entre elas passa pelo PostgreSQL e pelo Kafka:

- a transferência acontece em uma única transação no PostgreSQL, que grava saldos, a transferência, os dois lançamentos do extrato e o evento na tabela `outbox_events`;
- o `OutboxRelay` lê os eventos pendentes e publica no tópico `transfers.completed`;
- o `TransferCompletedListener` (consumer group `notification-service`) consome o evento e o `NotificationService` avisa quem pagou e quem recebeu. O envio é simulado pelo `LogNotificationClient`, que só escreve no log;
- mensagens que continuam falhando depois das tentativas vão para `transfers.completed-dlt`.

### Fluxo de uma transferência

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant S as TransferService
    participant DB as PostgreSQL
    participant R as OutboxRelay
    participant K as Kafka
    participant N as Listener e NotificationService

    C->>S: POST /api/v1/transfers com Idempotency-Key
    S->>DB: SELECT FOR UPDATE nas duas contas, em ordem crescente de id
    S->>DB: procura a Idempotency-Key
    alt chave já usada com o mesmo corpo
        S-->>C: 200 OK com a transferência original
    else chave nova
        S->>DB: saldos, transfer, 2 movements e outbox_event no mesmo COMMIT
        S-->>C: 201 Created com Location
    end
    R->>DB: eventos pendentes com FOR UPDATE SKIP LOCKED
    R->>K: publica em transfers.completed com key = transferId
    R->>DB: marca published_at
    K->>N: entrega ao grupo notification-service
    N->>N: notifica pagador e recebedor
```

## Como rodar

Com Docker instalado, o comando abaixo sobe PostgreSQL, Kafka, duas réplicas da API e o nginx na porta 8080:

```bash
docker compose up --build
```

Para testar com mais réplicas, use `docker compose up --build --scale app=3`. O nginx resolve o nome `app` a cada poucos segundos, então novas réplicas passam a receber requisições sem reiniciar nada. As notificações aparecem no log das réplicas cerca de meio segundo depois da transferência:

```bash
docker compose logs app | grep "Notification sent"
```

Para rodar a API direto pelo Maven é preciso Java 21, além do Docker para o PostgreSQL e o Kafka. As duas opções abaixo usam a porta 8080, então, se o stack completo do Compose estiver no ar, pare-o antes com `docker compose down`:

```bash
# sobe a API com PostgreSQL e Kafka em containers do Testcontainers
./mvnw spring-boot:test-run

# ou usa a infraestrutura do Compose e roda só a API pelo Maven
docker compose up -d postgres kafka
./mvnw spring-boot:run
```

No Compose, o PostgreSQL fica na porta 5433 do host para não conflitar com uma instalação local, e a configuração padrão da aplicação já aponta para ela.

Testes:

```bash
./mvnw test     # testes unitários, não precisa de Docker
./mvnw verify   # unitários e de integração (precisa de Docker) e relatório do JaCoCo
```

O relatório de cobertura fica em `target/site/jacoco/index.html`. No GitHub Actions o pipeline roda `./mvnw -B verify` e publica esse relatório como artefato.

## Usando a API

A documentação interativa fica em http://localhost:8080/swagger-ui.html (o JSON do OpenAPI em `/v3/api-docs`).

Em `postman/digital-bank-api.postman_collection.json` há uma collection com todas as rotas e os casos de erro, cada requisição com testes. Rodada inteira em ordem, ela abre duas contas próprias, transfere entre elas e confere saldos, idempotência e extrato, sem depender do estado do banco. Dá para importar no Postman ou rodar pelo terminal com `npx newman run postman/digital-bank-api.postman_collection.json`.

O banco já começa com cinco contas:

| id | nome | saldo inicial |
|---|---|---|
| `11111111-1111-1111-1111-111111111111` | Ana Souza | 1000.00 |
| `22222222-2222-2222-2222-222222222222` | Bruno Lima | 500.00 |
| `33333333-3333-3333-3333-333333333333` | Carla Mendes | 2500.00 |
| `44444444-4444-4444-4444-444444444444` | Diego Rocha | 150.00 |
| `55555555-5555-5555-5555-555555555555` | Elisa Prado | 10000.00 |

Abrir uma conta (`GET /api/v1/accounts` lista as contas e `GET /api/v1/accounts/{id}` mostra o saldo):

```bash
curl -i -X POST http://localhost:8080/api/v1/accounts \
  -H 'Content-Type: application/json' \
  -d '{"name": "Fernanda Alves", "initialBalance": 250.00}'
```

Transferir de Ana para Bruno. A `Idempotency-Key` é gerada pelo cliente e identifica a operação:

```bash
curl -i -X POST http://localhost:8080/api/v1/transfers \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 3f1c9a7e-2b4d-4e8a-9c61-5d7b8e0f1a23' \
  -d '{"sourceAccountId": "11111111-1111-1111-1111-111111111111", "targetAccountId": "22222222-2222-2222-2222-222222222222", "amount": 150.00}'
```

A primeira chamada responde `201 Created` com o header `Location: http://localhost:8080/api/v1/transfers/{id}`. Repetir exatamente o mesmo comando responde `200 OK` com a mesma transferência e não move o dinheiro de novo. Usar a mesma chave com outro valor ou outras contas responde `409 Conflict`.

Consultar o extrato de Ana, do lançamento mais recente para o mais antigo:

```bash
curl 'http://localhost:8080/api/v1/accounts/11111111-1111-1111-1111-111111111111/statement?page=0&size=20'
```

```json
{
  "content": [
    {
      "id": "a1d363fb-a13e-4221-bd21-4ad73b29c181",
      "transferId": "de33209a-0af3-4a01-82cf-326647bd766a",
      "type": "DEBIT",
      "amount": 150.00,
      "balanceAfter": 850.00,
      "counterpartyAccountId": "22222222-2222-2222-2222-222222222222",
      "createdAt": "2026-12-01T16:20:55.747498Z"
    }
  ],
  "page": 0,
  "size": 20,
  "hasNext": false
}
```

Os erros seguem o formato Problem Details (RFC 9457), com `Content-Type: application/problem+json`. Exemplo de saldo insuficiente:

```json
{
  "title": "Insufficient balance",
  "status": 422,
  "detail": "Account 44444444-4444-4444-4444-444444444444 does not have enough balance for this operation."
}
```

| status | quando |
|---|---|
| 201 | conta aberta ou transferência realizada, com header `Location` |
| 200 | consultas e repetição de uma transferência com a mesma chave e o mesmo corpo |
| 400 | corpo inválido, valor com mais de duas casas decimais, `Idempotency-Key` ausente, `page` ou `size` fora do limite (o campo `errors` mostra cada problema) |
| 404 | conta ou transferência inexistente |
| 409 | `Idempotency-Key` já usada em outra transferência |
| 422 | saldo insuficiente ou conta de origem igual à de destino |
| 503 | nenhuma conexão livre com o banco a tempo; o header `Retry-After` indica quando tentar de novo, com a mesma `Idempotency-Key` |

## Decisões de design

**Concorrência com lock pessimista ordenado.** A transferência trava as duas contas com `SELECT ... FOR UPDATE`, sempre em ordem crescente de id. Assim, uma transferência de A para B e outra de B para A ao mesmo tempo nunca ficam esperando uma pela outra, e o deadlock não acontece. Preferi lock pessimista a lock otimista com `@Version` porque, numa conta muito movimentada, o otimista faria boa parte das requisições falhar e tentar de novo; com o lock elas entram em fila na linha da conta e cada uma enxerga o saldo já atualizado. A transação é curta: duas linhas travadas, alguns inserts e nenhuma chamada remota.

**Constraint no banco como última defesa.** A tabela `accounts` tem `check (balance >= 0)`. A regra de saldo está na entidade `Account`, mas se algum bug passar por ela o PostgreSQL recusa o saldo negativo.

**Idempotência.** O header `Idempotency-Key` é obrigatório (até 100 caracteres) e fica gravado na transferência com índice único. A busca pela chave acontece depois dos locks: em READ COMMITTED, uma repetição concorrente espera o lock e, quando consegue, já enxerga a transferência confirmada e devolve `200`. Se a mesma chave chegar ao mesmo tempo para pares de contas diferentes, os locks não se cruzam, e quem resolve é o índice único, que vira `409`.

**Transactional outbox em vez de dual write.** Publicar no Kafka dentro da transação abre duas falhas: o commit falhar depois da mensagem enviada (notificação de uma transferência que não existe) ou o Kafka falhar depois do commit (transferência sem notificação). Por isso o evento é gravado em `outbox_events` na mesma transação da transferência, e o `OutboxRelay` publica os pendentes a cada 500 ms, em lotes de até 100. Ele envia o lote inteiro e só depois espera os acks, então a latência do broker é paga uma vez por lote, e não uma vez por evento. Escolhi o Kafka para tirar a notificação do caminho da requisição: se o provedor de notificação ficar lento ou fora do ar, as transferências continuam funcionando e as mensagens esperam no tópico. O consumer group também permite dividir o consumo entre réplicas.

**Entrega at-least-once e DLT.** Se a aplicação cair entre o ack do Kafka e a marcação do evento como publicado, ele é publicado de novo, então o cliente pode receber uma notificação repetida. Aceitei isso de forma consciente, e deduplicar pelo `transferId` no consumidor está nos próximos passos. Com o Kafka fora do ar, o producer desiste da mensagem em até 4 s (`delivery.timeout.ms`), antes dos 5 s que o relay espera pelo ack. Assim, cada nova tentativa do relay substitui a anterior em vez de deixar cópias no buffer, e uma queda do broker não multiplica as notificações. No consumo, falhas são tentadas de novo com backoff exponencial (1 s, 2 s e 4 s) e depois vão para `transfers.completed-dlt`. Uma mensagem com JSON inválido vai direto para a DLT, porque tentar de novo não resolveria. As mensagens da DLT podem ser lidas com:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic transfers.completed-dlt --from-beginning
```

**Extrato como livro de lançamentos.** Cada transferência gera dois `movements`, um débito na origem e um crédito no destino, com a contraparte e o saldo logo após o lançamento (`balance_after`). O saldo atual continua guardado na conta, então consultá-lo não exige somar o histórico. O `created_at` do lançamento vem do relógio do PostgreSQL (`clock_timestamp()`), lido no INSERT, quando a conta já está travada. Assim, a ordem do extrato acompanha a ordem real dos lançamentos e não depende do relógio de cada réplica. O extrato lê apenas os lançamentos da conta por um índice `(account_id, created_at desc, id desc)`, que é exatamente a ordenação da consulta, e pagina com `hasNext` em vez de `count(*)`, que ficaria mais lento à medida que o histórico cresce.

**Dinheiro.** Uso `BigDecimal` com duas casas e `NUMERIC(19,2)` no banco. Valores com frações de centavo são recusados com `400` em vez de arredondados.

**Virtual threads e o pool de conexões.** Com `spring.threads.virtual.enabled`, cada requisição roda numa virtual thread, que é barata para ficar bloqueada esperando I/O ou lock. O limite real passa a ser o pool de conexões: 10 por réplica (configurável em `DB_POOL_SIZE`), com timeout de 5 s para obter uma conexão. Em sobrecarga a requisição falha rápido com `503` e `Retry-After` em vez de acumular milhares de threads esperando, e o cliente pode repetir com segurança graças à `Idempotency-Key`.

**Erros em Problem Details.** Um `@RestControllerAdvice` converte as exceções de negócio, cada uma com seu status e título, e as falhas de validação, que trazem o mapa `errors` com campo e mensagem. Falhas passageiras do banco viram `503`. Erros inesperados viram `500` com uma mensagem genérica e o stack trace fica só no log.

**Organização e banco.** Organizei o código por camadas porque o projeto é pequeno e essa estrutura é reconhecida de imediato por quem abre o repositório. O schema é versionado em migrations do Flyway e o Hibernate roda com `ddl-auto: validate`, ou seja, apenas confere se as entidades batem com as tabelas e nunca altera o banco.

### Escalabilidade

A API pode rodar com N réplicas idênticas, como num Deployment do Kubernetes com HPA, sem mudar nada no código:

- nenhuma réplica guarda estado em memória. Locks de linha e o índice único da `Idempotency-Key` ficam no PostgreSQL, então uma repetição pode cair em qualquer réplica e recebe a mesma resposta;
- todas as réplicas rodam o `OutboxRelay`, e o `FOR UPDATE SKIP LOCKED` garante que cada evento seja pego por uma só;
- o Kafka divide as 3 partições do tópico entre as réplicas do grupo `notification-service`, e a chave da mensagem (`transferId`) distribui os eventos entre as partições. Cada partição é lida por um consumidor do grupo por vez, então o número de partições é o limite de paralelismo das notificações;
- o Flyway trava a execução das migrations no banco, então duas réplicas subindo juntas não conflitam;
- o Spring Boot já faz graceful shutdown e expõe `/actuator/health/liveness` e `/actuator/health/readiness` para as probes. No container, a JVM dimensiona o heap pelo limite de memória (`-XX:MaxRAMPercentage=75`).

O gargalo passa a ser o PostgreSQL: cada réplica abre seu próprio pool, então réplicas vezes `DB_POOL_SIZE` precisa caber no `max_connections`. Os próximos passos aqui seriam um PgBouncer na frente do banco e uma réplica de leitura para o extrato.

## Testes

Os testes unitários (`*Test`, Surefire) usam JUnit, Mockito e AssertJ e não dependem de Docker. Eles cobrem as regras de saldo da entidade `Account`, o `TransferService` com mocks (inclusive a ordem dos locks verificada com `InOrder`, a repetição pela chave, o conflito e o evento gravado no outbox), o `OutboxRelay`, o listener, os textos das notificações e os controllers com `@WebMvcTest`, conferindo cada status e o formato do Problem Details.

Os testes de integração (`*IT`, Failsafe) sobem PostgreSQL e Kafka reais com Testcontainers e compartilham um único contexto do Spring. Neles a espera por uma conexão do pool sobe para 30 s, para que uma máquina lenta não transforme a fila de requisições dos testes de concorrência em falha. Os mais importantes são os de concorrência:

- 50 transferências simultâneas de 10,00 a partir de uma conta com 100,00: exatamente 10 passam (`201`), 40 são recusadas (`422`) e os saldos terminam em 0,00 e 100,00;
- 200 transferências aleatórias nos dois sentidos entre duas contas, em virtual threads: o dinheiro total se conserva, nenhum saldo fica negativo, todas as respostas são `201` ou `422` (sem deadlock) e o extrato fecha lançamento a lançamento com o `balance_after`;
- 20 requisições simultâneas com a mesma `Idempotency-Key`: uma resposta `201`, as demais `200`, todas com o mesmo id, e o dinheiro sai uma vez só;
- a mesma chave usada ao mesmo tempo para 10 pares de contas diferentes: uma transferência criada e nove `409`.

O `NotificationFlowIT` verifica a notificação do pagador e do recebedor depois de uma transferência e que uma mensagem ilegível termina na DLT.

## Próximos passos

- Autenticação e autorização (OAuth2/JWT), garantindo que só o dono da conta transfira a partir dela.
- Deduplicar notificações pelo `transferId` no consumidor.
- Limpar ou particionar a `outbox_events`, que hoje só cresce.
- Observabilidade: métricas com Micrometer e tracing distribuído propagado pelo Kafka.
- Rate limiting por cliente no gateway.
