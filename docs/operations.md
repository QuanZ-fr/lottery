# Operations console

A read-only page for operators to search activities by id, exact name and creator, with paging. It reads
through the same application service and MyBatis mapper as the rest of the service. The stock shown is the
database value, which can lag behind the Redis counter while the asynchronous sync runs.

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
