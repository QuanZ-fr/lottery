package com.lottery.domain.support.sharding;

/**
 * Selects the user database and table for the current thread.
 * <p>
 * User data (participations and draw orders) is split across {@link #databaseCount()} databases,
 * each holding {@link #tableCount()} copies of the sharded tables. Activity and prize data stays
 * in the main database. Always call {@link #clear()} in a {@code finally} block.
 */
public interface ShardRouter {

    /** Routes to the database and table that own the given user id. */
    void route(String userId);

    /**
     * Routes to an explicit location, used by jobs that scan every shard.
     *
     * @param database 1-based database number
     * @param table    0-based table number
     */
    void routeTo(int database, int table);

    void clear();

    int databaseCount();

    int tableCount();
}
