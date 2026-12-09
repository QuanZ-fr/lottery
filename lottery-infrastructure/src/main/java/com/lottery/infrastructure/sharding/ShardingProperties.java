package com.lottery.infrastructure.sharding;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Database layout, bound from {@code lottery.datasource}.
 *
 * @param main       database for activities, strategies, prize stock and reservations
 * @param shards     user databases holding participations and draw orders
 * @param tableCount copies of each sharded table inside one user database; the shard migrations create 4
 * @param migrate    run the Flyway migrations on start-up
 * @param demoData   also load the demo activity (local runs only)
 */
@ConfigurationProperties("lottery.datasource")
public record ShardingProperties(
        Database main,
        List<Database> shards,
        @DefaultValue("4") int tableCount,
        @DefaultValue("true") boolean migrate,
        @DefaultValue("false") boolean demoData) {

    /** Number of order tables the shard migrations create in each user database. */
    public static final int SUPPORTED_TABLE_COUNT = 4;

    public ShardingProperties {
        if (tableCount != SUPPORTED_TABLE_COUNT) {
            throw new IllegalArgumentException("lottery.datasource.table-count must be " + SUPPORTED_TABLE_COUNT
                    + ": the shard migrations create that many order tables. Changing it needs new migrations and a"
                    + " data migration, since users move to other tables.");
        }
        if (shards == null || shards.isEmpty()) {
            throw new IllegalArgumentException("Configure at least one user database in lottery.datasource.shards");
        }
    }

    /**
     * Connection settings of one database. A shard without credentials uses those of the main database.
     */
    public record Database(String url, String username, String password) {

        Database orCredentialsOf(Database main) {
            return username == null ? new Database(url, main.username(), main.password()) : this;
        }
    }
}
