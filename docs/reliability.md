# Draw and delivery reliability

## Activity stock

Redis holds the live stock counter and a sorted set of pending units per activity. Before calling Redis,
the request writes a hold row for its participation ID in the user shard. One Lua operation then checks
capacity, reserves a unit and marks the participation ID as pending. A sold-out answer or a Redis error
removes the hold, and so does a participation write refused as a concurrent request. The user shard writes
the participation and deletes the hold in the same transaction. After commit the application confirms the unit. A known concurrent insert failure releases
the unit. A second release has no effect. If a database failure leaves the commit result unknown, the
application leaves the unit pending for reconciliation.

Each minute the stock job looks up pending units older than the configured threshold (10 minutes by
default). The recovery job and the writer lock the same row on the user's shard. If the writer commits
first, the job confirms the Redis unit. If recovery gets the lock first, it commits a release marker before
returning the unit to Redis. A late writer sees the marker and cannot create the participation or debit the
user's quota. If the Redis release fails, the job can retry it against the same marker. The guard rows for
recorded takes are removed in the transaction. Release markers are kept so a delayed writer cannot reuse
the same take. The job also recomputes the displayed stock from actual participation counts.

When the Redis counter is missing, it is rebuilt from the user shards: recorded participations plus open
holds. Each shard is read in one repeatable-read snapshot, so a participation recorded during the rebuild is
counted once, as a record or as a hold. Holds become pending units in the rebuilt sorted set, and their own
Lua call does not count them twice. A request that wrote its hold after the snapshot takes its unit from the
rebuilt counter. So a request that took the last unit before Redis lost its data still counts, and a second
request cannot take that unit again.

A rebuild first writes a random ticket to Redis, then reads the snapshot, and sets the counter only if its
ticket is still there. A second data loss during a slow rebuild removes the ticket, and a later rebuild
replaces it, so a snapshot older than either is discarded and read again. It cannot hide participations
recorded after it was taken.

Holds can exceed the stock after a rebuild, for example a request that was refused by the lost counter but
had not removed its hold yet. A held request finds itself pending but is refused while the count is above
the stock, and the stock job releases the extra units after the threshold. During such an incident the
activity can sell less than its stock for up to the threshold; it never sells more. Local Compose uses Redis
AOF so that rebuilds stay rare. Keep the stale threshold above normal request latency to avoid cancelling
legitimately slow requests.

A request that stops after writing its hold but before Redis counts its unit leaves a hold that no pending
unit points to. The stock job also lists holds older than the threshold from the shards and releases them
under the same lock, so a later rebuild does not count them as used.

A counter that survives with old data is harder to see than one that is lost: a failover to a replica that
missed the last takes, or a restore from a backup, gives a counter that grants those units again. Redis
cannot rule that out, so the stock cap is kept in the main database as well. Each unit Redis grants is then
claimed in `activity_stock_claim`, in the same transaction as a conditional increment of
`activity.stock_claimed` (`stock_claimed < stock_count`). A take whose claim is refused gives its Redis unit
and its hold back and gets `SOLD_OUT`, whatever Redis said, before anything is recorded. Only units Redis
grants reach the database, so the activity row is updated at most once per unit of stock, not per request.
A claim is confirmed once the participation is recorded. It is released only when the take is known never to
record: refused by its own request, or marked released under the shard lock by the stock job. The job also
settles unconfirmed claims older than the threshold, for requests that stopped between claiming and
recording. A claim stuck there makes the activity sell less for up to the threshold, never more.

An activity created before the ledger has participations without claims. Its ledger starts on its first
claim: until then no claim commits, and the earlier version's processes are stopped, so nothing can be
recorded meanwhile. Unconfirmed claims are settled first under the user database's lock: a claim whose take
is recorded is confirmed, any other take is marked released and its claim dropped. The claimed count is then
the participations recorded in the user databases, each counted once. A request that finds the ledger not
started starts it, or waits for another request to have done so, and tries its claim again. Activities
created later start at zero. Every ledger transaction locks the claim rows it touches (in key order) before
the activity row, so a start cannot deadlock with a claim or a release; a transaction InnoDB still picks as a
lock victim is rolled back whole and run again, up to three times, rather than failing the draw.

Two more measures keep the database from having to refuse often. With replicas, set
`lottery.stock.min-replica-acks` (`LOTTERY_STOCK_MIN_REPLICA_ACKS`) to their number: each take then waits
(`WAIT`, `lottery.stock.replica-ack-timeout`, 100 ms by default) until the replicas have the unit, and a unit
they did not acknowledge in time is given back and the request fails. WAIT covers the writes of one
connection, so it runs right after the take on the same connection; with Lettuce's shared connection, other
Redis commands of the instance wait behind it for one replication round trip. WAIT makes a lost write less
likely but does not make it impossible. The stock job also checks the counter against the recorded
participations, read once before and once after the counter (its count and its pending units are read in one
script). A healthy counter counts every take recorded before it is read, and no more than the takes
recorded after it is read plus its pending units. One that counts fewer (behind: Redis restored an old
state) or more (ahead: Redis lost pending units, which can then never be given back, and the activity would
look sold out for good) is dropped. The job logs an error and counts `lottery.stock.counter.discarded`
(alert on any), and the next take rebuilds the counter from the user databases.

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

The consumer locks the order, reads the prize from the database, and skips orders already delivered, held
or not yet due.
It logs and counts a new delivery after the transaction commits. Kafka delivery failures are retried
with exponential back-off (1, 2 and 4 seconds), then moved to the topic's dead-letter queue. If writing the
dead-letter topic fails, the source offset stays uncommitted. The database resend also covers old published
orders whose messages reached the dead-letter queue or were lost.

Publishing never runs on the request thread. Sends go through a pool of 4 threads with a queue of 10,000
events (`lottery.kafka.send-threads`, `send-queue`), and the producer waits at most 2 seconds for metadata
or buffer space. While Kafka is unreachable the queue fills and further events are refused at once: their
orders stay unpublished for the retry job, and participation events, which only refresh the displayed
stock, are dropped.

### Grant types and held orders

The strategy's grant type is stored on each order:

- `IMMEDIATE`: published right after the draw.
- `SCHEDULED`: recorded, then published by the retry job once the strategy's grant date has passed.
- `MANUAL`: recorded as held. An operator releases it.

An order that is still undelivered after `lottery.delivery.max-resends` database resends (5 by default, 30
minutes apart) is held too, for example when the provider no longer knows the award. A resend counts once
Kafka has acknowledged it. A resend refused by a full send queue or a Kafka outage does not count, because
it never reached the consumer. Held orders are not
resent automatically. The job logs each one and counts it in `lottery.invoices.held`; alert when that counter
grows. `GET /api/v1/admin/orders/held` lists them. Once the cause is fixed,
`POST /api/v1/admin/orders/release` with `userId` and `orderId` publishes the order again with a fresh
resend count. The 30 minutes before a resend start when Kafka acknowledges the previous send, not when the
job queued it, so a send that waited in the queue still gives the consumer its full delay.

An order this version cannot read, for example one with an award type it does not know, is held with an
error in the log instead of stopping the job for every other order. It shows in the held list with its raw
type (`UNKNOWN(99)`) and cannot be released until the type is corrected in the database. The job also runs
its unpublished and undelivered parts independently, so a failure in one does not stop the other.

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
  guard in version 5. Shard versions 6 and 7 add the stock hold columns and the order resend count. Version 8
  holds every undelivered manual-grant order, so that none is delivered without approval. That includes
  orders an operator released under version 7 that were not delivered yet: the database keeps no proof of a
  release, so they show up in the held list again and are released once more. Version 9 dates the stock
  holds so stale ones can be found, and version 10 widens `strategy_id` to 64 bits and indexes held orders by
  id. Main version 6 widens `rule_tree_node.tree_id`, main version 7 adds the stock ledger, and main version
  8 makes the activities that already exist start their ledger from their recorded participations. Applied
  migrations are never edited: a fix is a new version. Development commits `2e3218d` and `b0933f7` had
  other shard migrations at versions 8 to 11 (V9 `release_manual_orders_held_by_v8`, V10
  `stale_hold_time` and V11 `bigint_strategy_id_held_paging` in `2e3218d`; in `b0933f7`, a changed V7, V8
  `stale_hold_time` and V9 `bigint_strategy_id_held_paging`). A database migrated by either of them fails Flyway
  validation against this sequence and has no upgrade path: recreate it, as those commits were never
  released. The
  deployment uses four order tables per shard. A different shard layout requires a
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
