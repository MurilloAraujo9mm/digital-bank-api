# Digital Bank API

[![CI](https://github.com/MurilloAraujo9mm/digital-bank-api/actions/workflows/ci.yml/badge.svg)](https://github.com/MurilloAraujo9mm/digital-bank-api/actions/workflows/ci.yml)

API REST de um banco digital simplificado: abertura de contas, transferência entre contas, extrato e notificação de quem pagou e de quem recebeu.

O foco foi em três coisas: o saldo tem que continuar certo com muitas requisições ao mesmo tempo, o cliente pode repetir uma transferência sem o dinheiro sair duas vezes e nenhuma notificação se perde se algo cair no meio do caminho.

**Stack:** Java 21, Spring Boot 4.2, PostgreSQL 17 + Flyway, Kafka 4.4 (KRaft), Docker Compose com nginx, JUnit 6 + Testcontainers, GitHub Actions.

## Arquitetura

```mermaid
flowchart TB
    C[Cliente] --> LB[nginx]
    LB --> API[API Spring Boot<br/>N réplicas]
    API -- "uma transação: saldos, transferência,<br/>extrato e evento no outbox" --> DB[(PostgreSQL)]
    DB -- "OutboxRelay lê os eventos pendentes" --> API
    API -- "publica" --> T[[Kafka: transfers.completed]]
    T --> N[TransferCompletedListener<br/>NotificationService]
    N -. "falhou depois das tentativas" .-> DLT[[Kafka: transfers.completed-dlt]]
```

A API não guarda estado. Tudo que precisa ser coordenado entre réplicas fica no PostgreSQL (locks, chave de idempotência, outbox) ou no Kafka (consumer group das notificações). O envio da notificação é simulado e só escreve no log.

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant S as TransferService
    participant DB as PostgreSQL
    participant R as OutboxRelay
    participant K as Kafka
    participant N as NotificationService

    C->>S: POST /api/v1/transfers com Idempotency-Key
    S->>DB: SELECT FOR UPDATE nas duas contas, em ordem de id
    S->>DB: procura a Idempotency-Key
    alt chave já usada com o mesmo corpo
        S-->>C: 200 com a transferência original
    else chave nova
        S->>DB: saldos, transferência, 2 lançamentos e evento no mesmo COMMIT
        S-->>C: 201 Created
    end
    R->>DB: eventos pendentes (FOR UPDATE SKIP LOCKED)
    R->>K: publica com key = transferId
    K->>N: notifica pagador e recebedor
```

### Na AWS

Como o projeto ficaria rodando na AWS. O fonte está em `docs/aws-architecture.drawio` e abre no [diagrams.net](https://app.diagrams.net/).

![Arquitetura na AWS](docs/aws-architecture.png)

| local (Docker Compose) | AWS |
|---|---|
| nginx | Application Load Balancer |
| réplicas da API | ECS Fargate com auto scaling |
| PostgreSQL | RDS PostgreSQL Multi-AZ, com RDS Proxy segurando o pool de conexões |
| Kafka | Amazon MSK |
| `LogNotificationClient` | Amazon SNS |
| variáveis de ambiente | Secrets Manager |

## Como rodar

Só precisa de Docker:

```bash
docker compose up --build
```

Sobe PostgreSQL, Kafka, duas réplicas da API e o nginx em http://localhost:8080. Para mais réplicas, `docker compose up --build --scale app=3`. As notificações aparecem no log:

```bash
docker compose logs app | grep "Notification sent"
```

Para rodar a API pelo Maven precisa de Java 21 (e a porta 8080 livre, então pare o Compose antes):

```bash
./mvnw spring-boot:test-run                                # sobe PostgreSQL e Kafka via Testcontainers
docker compose up -d postgres kafka && ./mvnw spring-boot:run   # ou usa os do Compose
```

Testes:

```bash
./mvnw test     # unitários, sem Docker
./mvnw verify   # unitários + integração (precisa de Docker) e cobertura em target/site/jacoco
```

## Usando a API

- Swagger: http://localhost:8080/swagger-ui.html
- Postman: `postman/digital-bank-api.postman_collection.json`, com todas as rotas, os casos de erro e testes em cada requisição. Rodando a collection inteira ela cria as próprias contas, então funciona com o banco em qualquer estado.

O banco já começa com cinco contas:

| id | nome | saldo |
|---|---|---|
| `11111111-1111-1111-1111-111111111111` | Ana Souza | 1000.00 |
| `22222222-2222-2222-2222-222222222222` | Bruno Lima | 500.00 |
| `33333333-3333-3333-3333-333333333333` | Carla Mendes | 2500.00 |
| `44444444-4444-4444-4444-444444444444` | Diego Rocha | 150.00 |
| `55555555-5555-5555-5555-555555555555` | Elisa Prado | 10000.00 |

| método | rota | o que faz |
|---|---|---|
| POST | `/api/v1/accounts` | abre uma conta |
| GET | `/api/v1/accounts` | lista as contas (paginado) |
| GET | `/api/v1/accounts/{id}` | mostra a conta e o saldo |
| POST | `/api/v1/transfers` | transfere (exige o header `Idempotency-Key`) |
| GET | `/api/v1/transfers/{id}` | mostra uma transferência |
| GET | `/api/v1/accounts/{id}/statement` | extrato, do mais recente para o mais antigo |

Abrir uma conta:

```bash
curl -i -X POST http://localhost:8080/api/v1/accounts \
  -H 'Content-Type: application/json' \
  -d '{"name": "Fernanda Alves", "initialBalance": 250.00}'
```

Transferir de Ana para Bruno:

```bash
curl -i -X POST http://localhost:8080/api/v1/transfers \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 3f1c9a7e-2b4d-4e8a-9c61-5d7b8e0f1a23' \
  -d '{"sourceAccountId": "11111111-1111-1111-1111-111111111111", "targetAccountId": "22222222-2222-2222-2222-222222222222", "amount": 150.00}'
```

A primeira chamada responde `201`. Repetir o mesmo comando responde `200` com a mesma transferência, sem mover o dinheiro de novo. A mesma chave com outro valor ou outras contas dá `409`.

Extrato da Ana:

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

Erros vêm em Problem Details (RFC 9457):

```json
{
  "title": "Insufficient balance",
  "status": 422,
  "detail": "Account 44444444-4444-4444-4444-444444444444 does not have enough balance for this operation."
}
```

| status | quando |
|---|---|
| 201 | conta aberta ou transferência feita |
| 200 | consultas, ou transferência repetida com a mesma chave e o mesmo corpo |
| 400 | corpo inválido, mais de duas casas decimais, sem `Idempotency-Key`, `page`/`size` fora do limite |
| 404 | conta ou transferência não existe |
| 409 | `Idempotency-Key` já usada em outra transferência |
| 422 | saldo insuficiente ou origem igual ao destino |
| 503 | banco sem conexão livre a tempo; tente de novo depois do `Retry-After`, com a mesma chave |

## Decisões

**Lock pessimista em ordem de id.** A transferência trava as duas contas com `SELECT ... FOR UPDATE`, sempre na mesma ordem. Assim A→B e B→A ao mesmo tempo não entram em deadlock. Escolhi lock pessimista em vez de otimista porque, numa conta muito movimentada, o otimista faria muita requisição falhar e tentar de novo. A tabela ainda tem `check (balance >= 0)` como última barreira.

**Idempotência.** A `Idempotency-Key` é obrigatória e tem índice único. A busca pela chave é feita depois dos locks, então uma repetição concorrente espera e já encontra a transferência pronta (`200`). Se a mesma chave vier para outras contas, o índice único barra (`409`).

**Outbox em vez de publicar direto no Kafka.** Publicar dentro da transação pode gerar notificação de transferência que deu rollback, ou transferência sem notificação se o Kafka falhar depois do commit. O evento é gravado na tabela `outbox_events` junto com a transferência, e o `OutboxRelay` publica os pendentes a cada 500 ms, em lotes de até 100. Com o Kafka, a notificação sai do caminho da requisição: se o provedor ficar lento, as transferências não sentem.

**Entrega at-least-once.** Se a aplicação cair entre o ack do Kafka e marcar o evento como publicado, ele sai de novo e o cliente pode receber a notificação duas vezes. No consumo, cada falha é tentada de novo com backoff (1 s, 2 s, 4 s) e depois vai para a DLT. JSON inválido vai direto para a DLT. Para ler a DLT:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic transfers.completed-dlt --from-beginning
```

**Extrato.** Cada transferência gera dois lançamentos (débito e crédito) com o saldo logo depois (`balance_after`). O horário vem do relógio do PostgreSQL, não do de cada réplica, então a ordem do extrato é a ordem real. A paginação usa `hasNext` em vez de `count(*)`, que ficaria lento com o histórico crescendo.

**Dinheiro.** `BigDecimal` com duas casas e `NUMERIC(19,2)` no banco. Fração de centavo é recusada com `400`, nunca arredondada.

**Virtual threads.** Com virtual threads o limite real passa a ser o pool de conexões (10 por réplica, `DB_POOL_SIZE`). Sob sobrecarga a API responde `503` com `Retry-After` em vez de empilhar requisições, e o cliente repete com a mesma chave sem risco.

**Escalar.** Dá para subir N réplicas sem mudar código. Todas rodam o `OutboxRelay`, e o `SKIP LOCKED` garante que cada evento seja publicado por uma só. O Kafka divide as 3 partições do tópico entre as réplicas, e o Flyway trava as migrations para duas réplicas não aplicarem ao mesmo tempo. O gargalo vira o número de conexões do PostgreSQL, que se resolve com PgBouncer.

## Testes

Unitários com JUnit, Mockito e AssertJ (regras de saldo, `TransferService`, outbox, listener e controllers). Os de integração sobem PostgreSQL e Kafka reais com Testcontainers. Os principais testam concorrência:

- 50 transferências simultâneas de 10,00 de uma conta com 100,00: passam exatamente 10, e o saldo termina em zero.
- 200 transferências aleatórias nos dois sentidos entre duas contas: o total se conserva, nenhum saldo fica negativo e não há deadlock.
- 20 requisições simultâneas com a mesma chave: uma `201`, as outras `200`, e o dinheiro sai uma vez só.
- a mesma chave usada ao mesmo tempo em 10 pares de contas: uma transferência criada e nove `409`.

Também há teste para a notificação chegar a pagador e recebedor e para mensagem inválida terminar na DLT.
