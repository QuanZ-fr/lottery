package com.lottery.infrastructure.sharding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

/**
 * Hands out a connection to the user database chosen by the current route, or to the main database.
 * <p>
 * Inside a transaction the connection is taken once, so the route must be set before the transaction starts.
 */
public class ShardRoutingDataSource extends AbstractRoutingDataSource implements AutoCloseable {

    private final List<DataSource> all = new ArrayList<>();

    /**
     * @param main   activities, strategies, prize stock and reservations
     * @param shards user databases; index 0 is {@code db01}
     */
    public ShardRoutingDataSource(DataSource main, List<? extends DataSource> shards) {
        Map<Object, Object> targets = new HashMap<>();
        for (int i = 0; i < shards.size(); i++) {
            targets.put("db%02d".formatted(i + 1), shards.get(i));
        }
        setDefaultTargetDataSource(main);
        setTargetDataSources(targets);
        setLenientFallback(false);
        all.add(main);
        all.addAll(shards);
        afterPropertiesSet();
    }

    @Override
    protected Object determineCurrentLookupKey() {
        ShardLocation location = ShardContext.current();
        return location == null ? null : location.databaseKey();
    }

    @Override
    public void close() throws Exception {
        for (DataSource dataSource : all) {
            if (dataSource instanceof AutoCloseable closeable) {
                closeable.close();
            }
        }
    }
}
