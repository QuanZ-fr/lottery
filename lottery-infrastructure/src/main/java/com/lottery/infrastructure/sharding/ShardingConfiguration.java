package com.lottery.infrastructure.sharding;

import com.lottery.domain.support.sharding.ShardRouter;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Builds one connection pool per database, migrates each with Flyway and exposes a single routing
 * {@link DataSource} that MyBatis and the transaction manager use.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ShardingProperties.class)
public class ShardingConfiguration {

    @Bean
    public ShardRouter shardRouter(ShardingProperties properties) {
        return new HashShardRouter(properties.shards().size(), properties.tableCount());
    }

    @Bean
    @Primary
    public ShardRoutingDataSource dataSource(ShardingProperties properties) {
        HikariDataSource main = pool("lottery-main", properties.main());
        List<HikariDataSource> shards = IntStream.range(0, properties.shards().size())
                .mapToObj(i -> pool("lottery-db%02d".formatted(i + 1), properties.shards().get(i).orCredentialsOf(properties.main())))
                .toList();
        if (properties.migrate()) {
            if (properties.demoData()) {
                migrate(main, "classpath:db/migration/main", "classpath:db/demo");
            } else {
                migrate(main, "classpath:db/migration/main");
            }
            shards.forEach(shard -> migrate(shard, "classpath:db/migration/shard"));
        }
        return new ShardRoutingDataSource(main, shards);
    }

    @Bean
    public ShardRoutingAspect shardRoutingAspect(ShardRouter router) {
        return new ShardRoutingAspect(router);
    }

    @Bean
    public ShardTableInterceptor shardTableInterceptor() {
        return new ShardTableInterceptor();
    }

    private static HikariDataSource pool(String name, ShardingProperties.Database database) {
        HikariDataSource pool = new HikariDataSource();
        pool.setPoolName(name);
        pool.setJdbcUrl(database.url());
        pool.setUsername(database.username());
        pool.setPassword(database.password());
        return pool;
    }

    private static void migrate(DataSource dataSource, String... locations) {
        Flyway.configure().dataSource(dataSource).locations(locations).load().migrate();
    }
}
