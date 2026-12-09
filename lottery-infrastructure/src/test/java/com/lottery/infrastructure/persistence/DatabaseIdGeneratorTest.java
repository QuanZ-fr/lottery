package com.lottery.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.lottery.infrastructure.sharding.HashShardRouter;
import com.lottery.infrastructure.sharding.ShardRoutingDataSource;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class DatabaseIdGeneratorTest {

    @Test
    void concurrentInstancesAndARestartGetDisjointRangesFromTheMainDatabase() throws Exception {
        var main = H2Databases.create();
        var shard = H2Databases.create();
        try (var workers = Executors.newFixedThreadPool(2)) {
            new ResourceDatabasePopulator(new ClassPathResource("db/migration/main/V5__entity_ids.sql")).execute(main);
            var routing = new ShardRoutingDataSource(main, List.of(shard));
            var transactions =
                    new ShardTransactions(new HashShardRouter(1, 4), new DataSourceTransactionManager(routing));
            var jdbc = new JdbcTemplate(routing);
            var first = new DatabaseIdGenerator(jdbc, transactions);
            var second = new DatabaseIdGenerator(jdbc, transactions);
            CountDownLatch start = new CountDownLatch(1);

            var firstIds = workers.submit(() -> {
                start.await();
                return transactions.forUser("alice", status -> LongStream.generate(first::nextId)
                        .limit(600)
                        .boxed()
                        .toList());
            });
            var secondIds = workers.submit(() -> {
                start.await();
                return LongStream.generate(second::nextId).limit(600).boxed().toList();
            });
            start.countDown();
            List<Long> allocated = new java.util.ArrayList<>(firstIds.get(10, TimeUnit.SECONDS));
            allocated.addAll(secondIds.get(10, TimeUnit.SECONDS));

            long afterRestart = new DatabaseIdGenerator(jdbc, transactions).nextId();
            assertThat(allocated).hasSize(1_200).doesNotHaveDuplicates().allSatisfy(id -> assertThat(id)
                    .isBetween(1L << 62, afterRestart - 1));
        } finally {
            shard.shutdown();
            main.shutdown();
        }
    }
}
