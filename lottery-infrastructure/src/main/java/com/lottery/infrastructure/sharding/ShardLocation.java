package com.lottery.infrastructure.sharding;

/**
 * A user database (1-based) and a table copy inside it (0-based).
 */
public record ShardLocation(int database, int table) {

    /** Lookup key of the database in {@link ShardRoutingDataSource}, such as {@code db02}. */
    public String databaseKey() {
        return "db%02d".formatted(database);
    }

    /** Suffix of the table copy, such as {@code 003}. */
    public String tableSuffix() {
        return "%03d".formatted(table);
    }
}
