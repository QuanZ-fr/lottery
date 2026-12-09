package com.lottery.infrastructure.sharding;

import com.lottery.domain.support.sharding.ShardRouter;

/**
 * Spreads users over {@code databases * tables} slots with the same hash spreading as {@link java.util.HashMap}.
 * <p>
 * The slot count must be a power of two so that the bit mask distributes evenly. Changing either count
 * moves existing users to other slots, so it needs a data migration.
 */
public class HashShardRouter implements ShardRouter {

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

    @Override
    public void route(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("A user id is required to choose a shard");
        }
        int hash = userId.hashCode();
        int slot = (databaseCount * tableCount - 1) & (hash ^ (hash >>> 16));
        ShardContext.set(slot / tableCount + 1, slot % tableCount);
    }

    @Override
    public void routeTo(int database, int table) {
        if (database < 1 || database > databaseCount || table < 0 || table >= tableCount) {
            throw new IllegalArgumentException("No shard db%02d table %03d".formatted(database, table));
        }
        ShardContext.set(database, table);
    }

    @Override
    public void clear() {
        ShardContext.clear();
    }

    @Override
    public int databaseCount() {
        return databaseCount;
    }

    @Override
    public int tableCount() {
        return tableCount;
    }
}
