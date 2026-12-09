package com.lottery.infrastructure.sharding;

/**
 * Thread-bound shard location read by {@link ShardRoutingDataSource} and {@link ShardTableInterceptor}.
 */
final class ShardContext {

    private static final ThreadLocal<String> DATABASE = new ThreadLocal<>();
    private static final ThreadLocal<String> TABLE = new ThreadLocal<>();

    private ShardContext() {
    }

    static void set(int database, int table) {
        DATABASE.set("db%02d".formatted(database));
        TABLE.set("%03d".formatted(table));
    }

    /** Lookup key of the user database, or {@code null} for the main database. */
    static String database() {
        return DATABASE.get();
    }

    /** Table suffix such as {@code 003}, or {@code null} when no route is set. */
    static String table() {
        return TABLE.get();
    }

    static boolean isRouted() {
        return DATABASE.get() != null;
    }

    static void clear() {
        DATABASE.remove();
        TABLE.remove();
    }
}
