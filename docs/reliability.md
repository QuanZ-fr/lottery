# Draw and delivery reliability

## Activity stock

The activity stock (how many participations the activity accepts) is a Redis counter of units used. A Lua
script initialises it from MySQL when missing (with a TTL past the activity end), increments it and refuses
the increment above the total, all in one atomic step: there is no window where two requests both see the
last unit. If recording the participation fails afterwards (database error, concurrent request), the unit is
given back with a second script. The MySQL column is lowered asynchronously from a `lottery.participations`
event and only ever goes down, so it may lag the counter but never overstates what is left.

## Draw and prize stock

Prize stock lives in the main database; the user's participation and winning order live in the user's shard.
The two cannot share a transaction, so the draw is split into steps that can each be retried or reconciled.

1. **Reserve** (main database, one transaction). The draw decision is stored in `draw_reservation`, keyed by
   the participation id (`take_id`, unique). The prize stock is decremented in the same transaction. A second
   request for the same participation finds the existing reservation and reuses its decision, so stock is
   taken only once per participation, even under concurrent retries.
2. **Record** (user shard, separate transaction). While holding the reservation row lock, the participation is
   marked consumed and the winning order is inserted.
3. **Settle.** If the order was recorded, the reservation is confirmed. If the shard clearly rejected the order
   and no order exists, the stock is restored and the reservation deleted, in one main-database transaction.

If the process dies between the two commits, `DrawReservationRecoveryJob` runs every minute and handles
reservations older than five minutes: it locks the reservation, checks the user shard, then confirms it if the
order exists or restores the stock if it does not. A database error rolls the recovery back and leaves the
reservation for the next run.

Limits: the API has no client idempotency key, so a client retry that starts a *new* participation is a new
draw. Confirmed reservations are kept to block replays of old participation ids; production would need an
archiving policy for them.

## Prize delivery

The winning order is saved with a "pending delivery" Kafka state and acts as the outbox record.

- After the order is committed it is published to `lottery.invoices`, keyed by order id.
- If publishing fails, or the process stops first, `InvoiceRetryJob` scans every user table and republishes.
  A confirmed delivery state is never overwritten by a late failure callback.
- The consumer locks the order row, reads the prize from the database (not from the message), skips orders
  already delivered, and acknowledges the Kafka offset only after its transaction commits.
- Failures are retried three times with exponential back-off (1 s, 2 s, 4 s), then the message goes to
  `lottery.invoices.DLT`. Malformed messages go to
  the dead-letter topic at once. If writing to the dead-letter topic fails, the source offset is not committed.

Coupons, redeem codes and physical prizes are sent to the HTTP provider set in `lottery.award.provider-url`
as a JSON `POST` (`orderId` as a string, `userId`, `awardId`, `awardType`, `awardContent`). The provider must
deduplicate on the `Idempotency-Key` header and answer `200`, `201` or `204` once the prize is delivered,
including for a repeated request. `202`, timeouts and errors leave the order pending for a retry.

Without a provider URL, deliveries fail and are retried. `lottery.award.simulation-enabled=true` fakes them for
local runs only.

## Tests

`mvn verify` runs the domain unit tests (including a regression test for the activity stock given back on
failure) and the reliability tests against two in-memory databases with the real MyBatis mappers and the
shard routing: concurrent requests for the same participation, two participations competing for the last
prize, a shard that rejects the order, a crash between the two commits, and duplicate Kafka deliveries.
`mvn verify -Pintegration` adds an end-to-end test with MySQL, Redis and Kafka in Testcontainers: an activity
created through the admin API, launched, drawn and delivered.

## Operations

- Flyway applies `db/migration/main` to the main database and `db/migration/shard` to each user database on
  start-up. Changing the number of databases or tables moves users to other shards and needs a data migration.
- The application declares the Kafka topics and their `.DLT` topics (3 partitions each). Monitor dead-letter
  topics and consumer lag.
- Jobs use ShedLock (`shedlock` table), so any number of instances can run.
- Watch `lottery.draws{outcome="rejected"}` by `reason`, `lottery.invoices.republished` (outbox catching up)
  and the consumer lag of `lottery.invoices`.
