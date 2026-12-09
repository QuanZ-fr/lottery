package com.lottery.infrastructure.sharding;

import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Spreads users over {@code databases * tables} slots with the same hash spreading as {@link java.util.HashMap}.
 *
 * <p>The slot count must be a power of two so that the bit mask distributes evenly. Changing either count
 * moves existing users to other slots, so it needs a data migration.
 */
public final class HashShardRouter {

    private final int databaseCount;
    private final int tableCount;

    public HashShardRouter(int databaseCount, int tableCount) {
        int slots = databaseCount * tableCount;
        if (databaseCount < 1 || tableCount < 1 || Integer.bitCount(slots) != 1) {
            throw new IllegalArgumentException("databases * tables must be a power of two, got " + slots);
        }
        this.databaseCount = databaseCount;
        this.tableCount = tableCount;
    }

    public ShardLocation locate(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("A user id is required to choose a shard");
        }
        int hash = userId.hashCode();
        int slot = (databaseCount * tableCount - 1) & (hash ^ (hash >>> 16));
        return new ShardLocation(slot / tableCount + 1, slot % tableCount);
    }

    /** Every database and table, for jobs that scan all users. */
    public Stream<ShardLocation> all() {
        return IntStream.rangeClosed(1, databaseCount).boxed().flatMap(database -> IntStream.range(0, tableCount)
                .mapToObj(table -> new ShardLocation(database, table)));
    }
}
