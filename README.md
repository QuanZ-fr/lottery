# Lottery – marketing draw service

A backend for marketing prize draws: marketing staff create activities with a prize stock and a probability
table, an administrator reviews them, users take part and draw, and won prizes are delivered through an
external provider. Draws use durable prize reservations, a Redis activity counter with reconciliation, and
retryable prize delivery.

**Stack:** Java 25 · Spring Boot 4 · MyBatis · MySQL 8 (sharded) · Redis · Apache Kafka · Flyway · Caffeine ·
Spring Security (OAuth2 resource server, Keycloak) · Micrometer + OpenTelemetry · ShedLock · Testcontainers ·
Docker

## Architecture

| Module | Role | Depends on |
|---|---|---|
| `lottery-domain` | Business rules in plain Java: activity state machine, participation, draw algorithm, rule tree, prize delivery. Defines the repository interfaces. | nothing (no Spring) |
| `lottery-application` | Use cases (draw, activity administration), Kafka producers and consumers, scheduled jobs, metrics | domain |
| `lottery-infrastructure` | MyBatis repositories, shard routing, Redis stock counter and rate limiter, HTTP prize provider, Flyway scripts | domain |
| `lottery-interfaces` | Spring Boot app: REST API, admin API, operations console, security, configuration | all |

```
 client ──JWT──▶ REST API ──▶ DrawService
                    │            │ 1. take part      Redis pending stock unit + idempotency key (user shard)
              rate limit         │ 2. reserve prize  main DB: reservation row + prize stock, one transaction
               (Redis)           │ 3. record order   user shard: winning order + "pending delivery" flag
                                 ▼
                         Kafka lottery.invoices ──▶ InvoiceListener ──▶ HTTP prize provider (Idempotency-Key)
                                 ▲                                     │ failure: retry 1s/2s/4s, then .DLT topic
              InvoiceRetryJob ◀── orders never sent or still undelivered
```

### Key design points

- **Activity stock.** Each request records a hold in its user shard, then Redis atomically reserves a unit.
  A scheduled job settles stale units under the same shard lock used by the participation writer and
  refreshes the database display. If the Redis counter is lost, it is rebuilt from recorded participations
  plus open holds, so requests in progress still count. Each unit Redis grants is also claimed in the main
  database, which never has more claims than units, so a counter Redis restores from an old state cannot
  oversell.
- **Idempotent draws.** Send a unique `Idempotency-Key` for each intended draw. A retry of a recorded draw
  resumes it or returns its existing result.
- **Sharding.** Participations and orders are split over 2 user databases × 4 tables, routed by a hash of the
  user id (`HashShardRouter`, `ShardRoutingDataSource`, a MyBatis interceptor that rewrites table names).
  Shard work runs in its own transaction (`ShardTransactions`), never inside a main-database transaction.
- **IDs across replicas.** The main MySQL database assigns disjoint ID ranges for participation and order IDs.
- **Consistency across databases without 2PC.** A reservation row in the main database records the draw
  decision; the order goes to the user shard in a separate transaction; a recovery job reconciles what a crash
  leaves behind. See [docs/reliability.md](docs/reliability.md).
- **Reliable delivery (outbox pattern).** The order row doubles as the outbox: it is saved as "pending",
  published to Kafka from a bounded pool outside the request thread, and a scheduled job retries unpublished
  invoices and published orders still undelivered. Scheduled grants wait for their date. Manual grants, and
  orders still undelivered after 5 resends, are held for an operator.
- **Idempotent consumers.** The consumer locks the order row, skips orders already delivered, commits the
  Kafka offset only after the work is done, and sends a stable `Idempotency-Key` to the provider.
- **Probabilities to six decimals.** Rates are `DECIMAL(7,6)`; the draw works in integer millionths with a
  `SecureRandom`, so a 0.05% prize is exactly 500 chances in a million.
- **Domain without framework.** The domain module is plain Java (records, sealed interfaces, enums with their
  transitions) and is unit-tested without Spring. Errors are one `LotteryException` carrying an `ErrorCode`.

## Run locally

Requirements: JDK 25, Docker. The local Compose ports are bound to loopback. Redis uses AOF.

```bash
docker compose up -d                       # MySQL, Redis, Kafka
export LOTTERY_JWT_SECRET='local-development-secret-change-me!'
export LOTTERY_DEMO_DATA=true LOTTERY_AWARD_SIMULATION_ENABLED=true
./mvnw -pl lottery-interfaces -am spring-boot:run
```

Or run everything in containers: `docker compose --profile app up -d --build` (JSON logs).

Flyway creates the tables on start-up; `LOTTERY_DEMO_DATA=true` adds two running demo activities
(`100001`, `100002`).

Draw a prize:

```bash
TOKEN=$(scripts/dev-token.sh alice)
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Idempotency-Key: demo-draw-1" \
  http://localhost:8081/api/v1/activities/100001/draws
```

Create and launch an activity as an administrator:

```bash
ADMIN=$(scripts/dev-token.sh nora lottery-admin)
curl -X POST -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
  -d @docs/examples/new-activity.json http://localhost:8081/api/v1/admin/activities
for action in submit approve start; do
  curl -X POST -H "Authorization: Bearer $ADMIN" http://localhost:8081/api/v1/admin/activities/200001/actions/$action
done
```

To use real identity-provider tokens instead, see [Keycloak](docs/operations.md#keycloak).

- API docs: http://localhost:8081/swagger-ui.html
- Health and metrics: http://localhost:8082/actuator/health and http://localhost:8082/actuator/prometheus
- Operations console: see [docs/operations.md](docs/operations.md)

## API

| Method | Path | Who | Description |
|---|---|---|---|
| `POST` | `/api/v1/activities/{activityId}/draws` | user | Take part and draw. `200` with `won: true/false` |
| `POST` | `/api/v1/draws/profile` | user | The rule tree recommends an activity from the supplied profile. Normal participation rules still apply. |
| `POST` | `/api/v1/admin/activities` | `lottery-admin` | Create an activity with its awards and strategy (`201`) |
| `GET` | `/api/v1/admin/activities` | `lottery-admin` | Search by id, name, creator, paged |
| `GET` | `/api/v1/admin/activities/{id}` | `lottery-admin` | Read one activity |
| `POST` | `/api/v1/admin/activities/{id}/actions/{action}` | `lottery-admin` | `submit`, `approve`, `reject`, `withdraw`, `start`, `close`, `open` |
| `GET` | `/api/v1/admin/orders/held?after=&size=` | `lottery-admin` | Orders waiting for an operator (manual grants, given-up deliveries), paged by order id |
| `GET` | `/api/v1/admin/orders/{orderId}?userId=` | `lottery-admin` | One order of a user and its delivery state |
| `POST` | `/api/v1/admin/orders/release` | `lottery-admin` | Send a held order again (`202`); body `{"userId": "...", "orderId": "..."}` |
| `GET` | `/ops/api/activities` | operator (HTTP Basic) | Operations console search |

API ID fields in responses are strings so JavaScript can preserve 64-bit values. Activity creation times need
an explicit offset, for example `2027-01-01T10:00:00Z`. The API returns times in UTC with `Z`.

Use the same `Idempotency-Key` (up to 64 characters) and user on a retry. The key is scoped to the user.
For direct draws, reusing a key from a different activity is a conflict. For profile draws, an existing key
reuses the first activity selected for that user.

Errors are RFC 9457 problem details with a stable `code`: `404` for unknown ids, `409` for conflicts
(`SOLD_OUT`, `CONCURRENT_REQUEST`, `INVALID_STATE_TRANSITION`), `422` for refused requests
(`ACTIVITY_NOT_RUNNING`, `NO_PARTICIPATION_LEFT`, `INVALID_ACTIVITY`…), `429` (`RATE_LIMITED`, with
`Retry-After`) above 5 draws per second per user. The user id is always the token's `sub`, never a request field.

Approved activities start and end on their own: a ShedLock job applies `start` / `close` every minute.

## Observability

- **Metrics** (Prometheus on the management port): `lottery.draws{outcome,reason}`, `lottery.draw` (latency), `lottery.prizes.delivered{type}`,
  `lottery.invoices.retried` and `lottery.invoices.sent`, plus the Spring, HikariCP, Kafka and JVM metrics.
- **Traces:** OpenTelemetry; the trace continues from the HTTP request through Kafka to the consumer. Set
  `TRACING_EXPORT_ENABLED=true` and `OTLP_TRACING_ENDPOINT` to send spans to a collector.
- **Logs:** `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs` gives one JSON object per line with trace and span ids (set
  in the Docker image).

## Quality

```bash
./mvnw verify                  # format check, unit and slice tests, coverage thresholds (no Docker)
./mvnw verify -Pintegration    # also real MySQL, Redis (Lua) and Kafka via Testcontainers
./mvnw spotless:apply          # format the code (palantir-java-format)
```

- Domain rules are unit-tested without Spring, including a regression test for the stock leak, the six-decimal
  probabilities and the state machine.
- Repositories run their real MyBatis SQL against H2 in MySQL mode; the reliability tests use two databases to
  cover concurrent draws for the last prize, crashes between the two commits and duplicate Kafka deliveries.
- Controllers are tested with `@WebMvcTest` and signed tokens (roles, Keycloak claims, rate limit).
- The end-to-end test creates an activity through the admin API, launches it, draws and waits for delivery.
- CI (GitHub Actions) runs all of it, uploads JaCoCo reports, builds the Docker image and, when a
  `SONAR_TOKEN` is configured, sends the analysis to SonarQube Cloud. Dependabot keeps dependencies current.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL`, `DB_SHARD1_URL`, `DB_SHARD2_URL` | `localhost` databases | Main and user databases |
| `DB_USERNAME`, `DB_PASSWORD` | `lottery` | Database credentials (shared by the shards) |
| `REDIS_HOST`, `KAFKA_BOOTSTRAP_SERVERS` | `localhost` | Redis and Kafka |
| `LOTTERY_ISSUER_URI` | – | Identity provider (e.g. Keycloak realm URL); tokens are checked with its keys |
| `LOTTERY_JWT_SECRET` | – | Without an issuer: HS256 key for local tokens, at least 32 bytes |
| `LOTTERY_LEGACY_TOPICS_ENABLED` | `false` | Consume the old invoice and participation topics during migration |
| `LOTTERY_AWARD_TYPE_FORMAT` | `NAME` | Award type in HTTP requests. Set `CODE` for providers that expect numeric codes. |
| `LOTTERY_AWARD_PROVIDER_URL` | – | Prize provider endpoint |
| `LOTTERY_AWARD_SIMULATION_ENABLED` | `false` | Fake deliveries when no provider is set (local only) |
| `LOTTERY_DEMO_DATA` | `false` | Load the demo activities |
| `LOTTERY_STOCK_MIN_REPLICA_ACKS` | `0` | Redis replicas that must hold a taken stock unit before it is granted; set it to the replica count |
| `MANAGEMENT_PORT` | `8082` | Health, info and Prometheus listener. Keep it on your internal network. |
| `LOTTERY_OPS_ENABLED`, `_USERNAME`, `_PASSWORD` | disabled | Operations console |
| `TRACING_EXPORT_ENABLED`, `OTLP_TRACING_ENDPOINT` | off | Send traces to an OpenTelemetry collector |

## Origin

Started from the open-source [Lottery](https://github.com/fuzhengwei/Lottery) course project (Apache 2.0) and
reworked: Spring Boot 2 / Java 8 → Spring Boot 4 / Java 25; Dubbo, Nacos and XXL-Job replaced by REST,
OAuth2/JWT and ShedLock; domain rewritten without Spring; in-house shard routing; Flyway migrations;
reliability fixes for stock, reservation, outbox delivery and idempotent consumers; admin API, observability,
Testcontainers and Docker Compose. See `NOTICE`.
