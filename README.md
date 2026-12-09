# Lottery – marketing draw service

A backend for marketing prize draws: operators configure activities with a prize stock, users take part
and draw a prize, and won prizes are delivered through an external provider. Built to stay correct under
concurrent traffic and partial failures (no overselling, no lost or double deliveries).

**Stack:** Java 21 · Spring Boot 4 · MyBatis · MySQL 8 (sharded) · Redis · Apache Kafka · Flyway ·
Spring Security (JWT) · ShedLock · Testcontainers · Docker

## Architecture

The code follows a layered DDD structure:

| Module | Role |
|---|---|
| `lottery-interfaces` | Spring Boot app: REST API, operations console, security, configuration, Flyway scripts |
| `lottery-application` | Use cases (draw process), Kafka producers/consumers, scheduled jobs |
| `lottery-domain` | Business rules: activity state machine, participation, draw algorithms, rule tree, prize delivery |
| `lottery-infrastructure` | MyBatis repositories, shard routing, Redis stock counter, HTTP prize provider |
| `lottery-common` | Shared constants and result types |

```
 client ──JWT──▶ REST API ──▶ draw process
                                 │ 1. take part      Redis INCR stock counter, user shard (participation)
                                 │ 2. reserve prize  main DB: reservation row + prize stock, one transaction
                                 │ 3. record order   user shard: winning order + "pending delivery" flag
                                 ▼
                         Kafka lottery_invoice ──▶ consumer ──▶ HTTP prize provider (Idempotency-Key)
                                 ▲                                   │ failure: retry ×3, then .DLT topic
              InvoiceRetryJob (outbox scan) ◀── orders never sent
```

### Key design points

- **No overselling.** Activity stock is an atomic Redis `INCR` counter; each stock unit is claimed once with
  `SET NX` and a TTL. Prize stock is decremented in MySQL inside the same transaction as the draw reservation.
- **Sharding.** Participations and orders are split over 2 user databases × 4 tables, routed by a hash of the
  user id (`HashShardRouter`, `ShardRoutingDataSource`, a MyBatis interceptor that rewrites table names).
- **Consistency across databases without 2PC.** A reservation row in the main database records the draw
  decision. The order is written to the user shard in a separate transaction; a recovery job reconciles
  reservations left behind by a crash (restore the stock, or confirm the order). See
  [docs/reliability.md](docs/reliability.md).
- **Reliable delivery (outbox pattern).** The order row doubles as the outbox: it is saved with a "not sent"
  flag, published to Kafka, and a scheduled job republishes anything not confirmed.
- **Idempotent consumers.** The consumer locks the order row, skips orders already delivered, commits the
  Kafka offset only after the work is done, and sends a stable `Idempotency-Key` to the provider.
- **One instance per job.** `@Scheduled` jobs use ShedLock (a lock row in MySQL), so several instances can
  run behind a load balancer.

## Run locally

Requirements: JDK 21, Docker.

```bash
docker compose up -d                       # MySQL, Redis, Kafka
export LOTTERY_JWT_SECRET='local-development-secret-change-me!'
export LOTTERY_DEMO_DATA=true LOTTERY_AWARD_SIMULATION_ENABLED=true
./mvnw -pl lottery-interfaces -am spring-boot:run
```

Or run everything in containers: `docker compose --profile app up -d --build`.

Flyway creates the tables on start-up; `LOTTERY_DEMO_DATA=true` adds a demo activity (`100001`).

Draw a prize:

```bash
TOKEN=$(scripts/dev-token.sh alice)
curl -X POST -H "Authorization: Bearer $TOKEN" http://localhost:8081/api/v1/activities/100001/draws
```

- API docs: http://localhost:8081/swagger-ui.html
- Health: http://localhost:8081/actuator/health
- Operations console: see [docs/operations.md](docs/operations.md)

## API

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/activities/{activityId}/draws` | Take part and draw. `200` with `won: true/false` |
| `POST` | `/api/v1/draws/quantified` | The rule tree picks the activity from user attributes, then draws |
| `GET` | `/ops/api/activities` | Operations: paged activity search (HTTP Basic) |

Business rejections are returned as RFC 9457 problem details: `409` when stock is exhausted or a concurrent
request won, `422` when the activity is not running or the user has no participations left. The user id is
always the `sub` claim of the token, never a request field.

## Tests

```bash
./mvnw verify                  # unit and slice tests (H2, mocks), no Docker needed
./mvnw verify -Pintegration    # also LotteryApplicationIT: MySQL, Redis and Kafka in Testcontainers
```

The reliability tests run the real MyBatis mappers against two in-memory databases and cover concurrent
draws for the last prize, crashes between the two database commits, and duplicate Kafka deliveries.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL`, `DB_SHARD1_URL`, `DB_SHARD2_URL` | `localhost` databases | Main and user databases |
| `DB_USERNAME`, `DB_PASSWORD` | `lottery` | Database credentials |
| `REDIS_HOST`, `KAFKA_BOOTSTRAP_SERVERS` | `localhost` | Redis and Kafka |
| `LOTTERY_JWT_SECRET` | – (required) | HS256 key to verify user tokens, at least 32 bytes |
| `LOTTERY_WORKER_ID` | `0` | Snowflake worker id, unique per instance (0–1023) |
| `LOTTERY_AWARD_PROVIDER_URL` | – | Prize provider endpoint |
| `LOTTERY_AWARD_SIMULATION_ENABLED` | `false` | Fake deliveries when no provider is set (local only) |
| `LOTTERY_DEMO_DATA` | `false` | Load the demo activity |
| `LOTTERY_OPS_ENABLED`, `_USERNAME`, `_PASSWORD` | disabled | Operations console |

## Origin

Started from the open-source [Lottery](https://github.com/fuzhengwei/Lottery) course project (Apache 2.0) and
reworked: Spring Boot 2 / Java 8 → Spring Boot 4 / Java 21; Dubbo, Nacos and XXL-Job replaced by REST,
JWT and ShedLock; in-house shard routing instead of a course library; Flyway migrations; reliability fixes for
stock reservation, outbox delivery and idempotent consumers; Testcontainers and Docker Compose. See `NOTICE`.
