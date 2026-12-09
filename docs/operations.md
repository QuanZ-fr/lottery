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
