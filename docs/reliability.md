# Draw and delivery reliability

## Activity stock

Redis holds the live stock counter and a sorted set of pending units per activity. One Lua operation checks
capacity, reserves a unit and marks its participation ID as pending. The user shard then writes the
participation. After commit the application confirms the unit. A known concurrent insert failure releases
the unit. A second release has no effect. If a database failure leaves the commit result unknown, the
application leaves the unit pending for reconciliation.

Each minute the stock job looks up pending units older than the configured threshold (10 minutes by
default). The recovery job and the writer lock the same row on the user's shard. If the writer commits
first, the job confirms the Redis unit. If recovery gets the lock first, it commits a release marker before
returning the unit to Redis. A late writer sees the marker and cannot create the participation or debit the
user's quota. If the Redis release fails, the job can retry it against the same marker. The guard rows for
recorded takes are removed in the transaction. Release markers are kept so a delayed writer cannot reuse
the same take. The job also recomputes the displayed stock from actual participation counts.

When the Redis counter is missing, it is rebuilt from recorded participations across the shards. Local
Compose uses Redis AOF. A complete Redis data loss during active writes can lose pending units, so quiesce
draw traffic during a rebuild after a data-loss incident. Keep the stale threshold above normal request
latency to avoid cancelling legitimately slow requests.

## Draw and prize stock

Prize inventory and reservations use the main database. Winning orders and participations use the user's
shard. The write steps are:

1. Reserve the draw result by unique `take_id` in the same main-database transaction that deducts prize stock.
2. While the reservation is locked, mark the participation drawn and save the winning order in a user-shard
   transaction. A losing draw marks the participation drawn too.
3. Confirm the reservation if the draw was recorded. Restore the prize stock if the write failed and no
   winning order exists.

Every minute, the recovery job pages through expired prize reservations by ID. A failure is retried in
the next cycle while later pages still get processed. A request that encounters an expired reservation
rechecks the participation and retries once if it remains unfinished. If another request completed it,
the service reads the stored result.

### Client retries

Send a fresh `Idempotency-Key` for each intended draw and repeat that key after a timeout. It is at most
64 characters and belongs to the authenticated user. Recorded keys resume unfinished draws or return the
existing result. A keyed draw and an unkeyed draw use separate participation paths. For direct draws, a key
used by another activity is rejected. For profile draws, a recorded key keeps the first selected activity
even if the recommendation changes. A request that races before the first participation commits can receive
a temporary rejection and retry with the same key.

Confirmed prize reservations are retained to guard against replays. Plan retention before archiving them
or pruning participation records.

## Prize delivery

The winning order acts as an outbox record. Kafka acknowledgement updates publishing status. The retry job
scans all shards for unpublished invoices, failed sends and published invoices still undelivered after 30
minutes. It claims the last group before sending so that it does not immediately retry the same rows.

The consumer locks the order, reads the prize from the database, and skips orders already delivered.
It logs and counts a new delivery after the transaction commits. Kafka delivery failures are retried
with exponential back-off (1, 2 and 4 seconds), then moved to the topic's dead-letter queue. If writing the
dead-letter topic fails, the source offset stays uncommitted. The database resend also covers old published
orders whose messages reached the dead-letter queue or were lost.

The HTTP provider receives `orderId` as a string, plus `userId`, `awardId`, `awardType` and
`awardContent`. The award type defaults to names such as `COUPON`. Set `LOTTERY_AWARD_TYPE_FORMAT=CODE`
for numeric types such as `3`. The provider must deduplicate on `Idempotency-Key` and return 200, 201
or 204 after delivery, including for a request it previously completed. HTTP 202, timeouts and errors
leave the order pending.
Local simulation is opt-in. Provider-side deduplication still matters when the provider completes the
delivery and the local database transaction does not commit.

## Upgrading an existing deployment

- Pause draws and stop the old instances before starting the new version. Old writers lack the stock guard.
  Flyway applies main and shard migrations separately, including the main ID sequence and the shard stock
  guard in version 5. The deployment uses four order tables per shard. A different shard layout requires a
  data migration.
- Set `LOTTERY_LEGACY_TOPICS_ENABLED=true` to consume `lottery_invoice` and `lottery_activity_partake`
  with the existing `lottery` consumer group. New events go to `lottery.invoices` and
  `lottery.participations`. Old invoices use the same locked delivery path as new invoices. Old
  participation messages refresh the display from committed records.
- Monitor consumer lag and both sets of dead-letter topics. The scheduled resend covers published but
  undelivered orders after 30 minutes. Disable the legacy listeners after the old lag reaches zero and
  any failed deliveries have been reconciled.
- Keep the existing provider format during cutover. Use `LOTTERY_AWARD_TYPE_FORMAT=CODE` for a provider
  that expects the original numeric format. An order keeps the same deduplication key across versions.
- Participation and order IDs now come from the main database in blocks of 256. Instances may leave gaps
  when they restart. IDs are unique across instances sharing that database and clients should treat them as
  opaque strings. Remove the old worker ID setting. If restoring the main database to an earlier point in time,
  stop all writers and advance the sequence above the largest surviving IDs before resuming.
- Scrape Prometheus and probe health on the management port (8082 by default).

## Verification

`./mvnw verify` runs the unit, web and SQL tests. `./mvnw clean verify -Pintegration` also exercises the
activity stock Lua scripts in Redis, the stock recovery race on MySQL and old invoice replay on Kafka.
