package com.lottery.infrastructure.sharding;

/** Thread-bound shard location read by {@link ShardRoutingDataSource} and {@link ShardTableInterceptor}. */
final class ShardContext {

    private static final ThreadLocal<ShardLocation> CURRENT = new ThreadLocal<>();

    private ShardContext() {}

    /** The current location, or {@code null} for the main database. */
    static ShardLocation current() {
        return CURRENT.get();
    }

    /** Sets the location; {@code null} goes back to the main database. */
    static void set(ShardLocation location) {
        if (location == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(location);
        }
    }
}
