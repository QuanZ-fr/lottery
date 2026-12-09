package com.lottery.infrastructure.sharding;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Database layout, bound from {@code lottery.datasource}.
 *
 * @param main       database for activities, strategies, prize stock and reservations
 * @param shards     user databases holding participations and draw orders
 * @param tableCount copies of each sharded table inside one user database
 * @param migrate    run the Flyway migrations on start-up
 * @param demoData   also load the demo activity (local runs only)
 */
@ConfigurationProperties("lottery.datasource")
public record ShardingProperties(Database main,
                                 List<Database> shards,
                                 @DefaultValue("4") int tableCount,
                                 @DefaultValue("true") boolean migrate,
                                 @DefaultValue("false") boolean demoData) {

    /**
     * Connection settings of one database. A shard without credentials uses those of the main database.
     */
    public record Database(String url, String username, String password) {

        Database orCredentialsOf(Database main) {
            return username == null ? new Database(url, main.username(), main.password()) : this;
        }
    }
}
