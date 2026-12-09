# Operations console

A read-only page for operators to search activities by id, exact name and creator, with paging. It reads
through the same application service and MyBatis mapper as the rest of the service. The stock shown is the
database value, which is refreshed from committed participation counts by the reconciliation job.

## Enable it

The console is disabled by default and has its own HTTP Basic login on `/ops/**`.

```bash
export LOTTERY_OPS_ENABLED=true
export LOTTERY_OPS_USERNAME=operator
read -rs LOTTERY_OPS_PASSWORD && export LOTTERY_OPS_PASSWORD   # 12+ characters, at most 72 UTF-8 bytes
```

Then open http://localhost:8081/ops/. Serve it behind HTTPS when it is reachable remotely.

## API

`GET /ops/api/activities?page=1&size=20` with optional `activityId`, `activityName` and `creator`; all given
filters must match. The maximum page size is 100. Activity ids are returned as strings so that the browser
shows ids above JavaScript's safe integer range exactly.

## Management endpoints

The application API listens on `8081`. Health, info and Prometheus listen on the separate
`MANAGEMENT_PORT` (default `8082`). In local Compose the host bindings use `127.0.0.1`.

```bash
curl http://localhost:8082/actuator/health
curl http://localhost:8082/actuator/prometheus
```

Keep the management listener reachable by probes and monitoring on the internal network.

## Held orders

Alert on increases of `lottery.invoices.held`: each one is a won prize that will not be delivered without an
operator. List them with `GET /api/v1/admin/orders/held?size=50`, and pass the page's `nextAfter` as
`after` for the next page (`nextAfter` is null on the last one). Look up one order with
`GET /api/v1/admin/orders/{orderId}?userId=...`. Fix the cause (provider configuration, retired award), then
release each one with `POST /api/v1/admin/orders/release`. Manual-grant orders show up in the same list.
After upgrading from version 7, so do manual-grant orders released then but not delivered yet: check them
and release them again. An
order shown with an `UNKNOWN(...)` award type cannot be released until its type is corrected in the database.

## Stock counter alerts

Alert on any increase of `lottery.stock.counter.discarded`. The log says whether the counter was behind
the recorded participations (Redis lost acknowledged writes: a failover to a replica that was behind, or a
restore) or ahead of them (Redis lost its pending units, so the activity looked sold out too early). When it
was behind, the stock ledger in the main database still refused every unit beyond the stock, so nothing was
oversold. The counter is rebuilt at the next take. With replicas, set `LOTTERY_STOCK_MIN_REPLICA_ACKS` to
their number to make this rare. Warnings about released stock claims mean requests stopped between claiming a unit and recording the
participation; the units are available again.

## Upgrading an existing deployment

For a deployment with an old Kafka backlog, stop the old instances and set
`LOTTERY_LEGACY_TOPICS_ENABLED=true` on the new instances. If the existing prize provider expects a
numeric award type, also set `LOTTERY_AWARD_TYPE_FORMAT=CODE`. Watch lag for the `lottery` group on
both old topics and check their dead-letter queues before disabling the legacy listeners. See
[the upgrade steps](reliability.md#upgrading-an-existing-deployment).

## Keycloak

Users and administrators normally get their tokens from an identity provider. Compose has a Keycloak with a
`lottery` realm for local tests (users `alice` / `alice` and `nora` / `nora`; `nora` has the
`lottery-admin` realm role):

```bash
docker compose --profile keycloak up -d
export LOTTERY_ISSUER_URI=http://localhost:8180/realms/lottery
./mvnw -pl lottery-interfaces -am spring-boot:run
TOKEN=$(curl -s -d grant_type=password -d client_id=lottery-web -d username=nora -d password=nora \
  http://localhost:8180/realms/lottery/protocol/openid-connect/token | jq -r .access_token)
```

With `LOTTERY_ISSUER_URI` set, the service downloads the realm's public keys and checks the issuer; set
`lottery.security.audience` to also require an audience. Roles are read from `realm_access.roles` (Keycloak)
or a top-level `roles` claim. The password grant of the `lottery-web` client is for local testing only.

## Activity lifecycle

`EDITING → submit → SUBMITTED → approve → APPROVED → start → RUNNING → close → CLOSED`, with `reject`,
`withdraw` back to editing, and `open` to reopen a closed activity. Each change is a compare-and-set on the
state column, so two administrators cannot apply conflicting actions. Approved activities are started at
their begin time and running ones closed after their end time by the `activityState` job.

Activity creation takes timestamps with offsets. Responses return UTC timestamps with `Z` and use strings
for 64-bit activity and strategy IDs. The example in [new-activity.json](examples/new-activity.json)
can be sent directly to the admin API.

The rule-tree draw endpoint recommends an activity from client-supplied profile data. The selected
activity runs the same eligibility checks as a direct draw.
