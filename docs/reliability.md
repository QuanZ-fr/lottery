# Draw and delivery reliability

## Activity stock

Redis holds the live stock counter and a sorted set of pending units per activity. One Lua operation checks
capacity, reserves a unit and marks its participation ID as pending. The user shard then writes the
participation. After commit the application confirms the unit. A known concurrent insert failure releases
the unit. A second release has no effect. If a database failure leaves the commit result unknown, the
application leaves the unit pending for reconciliation.

Each minute the stock job looks up pending units older than the configured threshold (10 minutes by
default). It confirms the unit if the corresponding participation exists and releases it otherwise. The job
also recomputes the display stock from participation counts across the user shards. Draw eligibility uses
the Redis counter. The display value can lag.

When the Redis counter is missing, it is rebuilt from recorded participations across the shards. Local
Compose uses Redis AOF. A complete Redis data loss during active writes can lose pending units, so quiesce
draw traffic during a rebuild after a data-loss incident. Keep the stale threshold above the maximum
lifetime of a participation write.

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
`awardContent`. It must deduplicate on `Idempotency-Key` and return 200, 201 or 204 after delivery,
including for a request it previously completed. HTTP 202, timeouts and errors leave the order pending.
Local simulation is opt-in. Provider-side deduplication still matters when the provider completes the
delivery and the local database transaction does not commit.

## Upgrading an existing deployment

- **Kafka topics.** The previous service used `lottery_invoice` and `lottery_activity_partake`; this version
  uses `lottery.invoices` and `lottery.participations`. Before switching consumers, pause old publishers
  and drain the old topics or bridge the outstanding records into the new format. Reconcile published but
  undelivered orders in the shards and monitor both generations of dead-letter topics during the cutover.
  The scheduled resend is a fallback for stale orders, not an immediate migration of the old backlog.
- **Provider contract.** This version sends string award types such as `COUPON`; older versions sent numeric
  codes. Update the provider or install a translation adapter before deploying the new caller. Keep the
  same order-based deduplication keys across the transition.
- **Database.** Flyway applies main and shard migrations separately. Shard version 4 adds the optional request
  key and supporting indexes. The deployment uses four order tables per shard; changing the shard layout
  needs a data migration.
- **Operations.** Scrape Prometheus and probe health on the management port (8082 by default). Watch the
  failed Kafka sends, retry volume, consumer lag and dead-letter topics.

## Verification

`./mvnw verify` runs the unit, web and SQL tests. `./mvnw clean verify -Pintegration` also exercises the
activity stock Lua scripts in Redis and the HTTP-to-Kafka flow against MySQL, Redis and Kafka containers.
