package com.lottery.infrastructure.persistence;

import com.lottery.domain.shared.IdGenerator;
import com.lottery.infrastructure.sharding.ShardTransactions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Reserves disjoint ranges of IDs in the main database before serving them locally. */
@Component
public final class DatabaseIdGenerator implements IdGenerator {

    private static final long RANGE_SIZE = 256;
    private static final String SEQUENCE = "participation_and_order";

    private final JdbcTemplate jdbc;
    private final ShardTransactions transactions;
    private long next;
    private long end;

    public DatabaseIdGenerator(JdbcTemplate jdbc, ShardTransactions transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    @Override
    public synchronized long nextId() {
        if (next == end) {
            next = transactions.inMain(status -> {
                long first = jdbc.queryForObject(
                        "SELECT next_id FROM lottery_id_sequence WHERE sequence_name = ? FOR UPDATE",
                        Long.class,
                        SEQUENCE);
                jdbc.update(
                        "UPDATE lottery_id_sequence SET next_id = ? WHERE sequence_name = ?",
                        Math.addExact(first, RANGE_SIZE),
                        SEQUENCE);
                return first;
            });
            end = next + RANGE_SIZE;
        }
        return next++;
    }
}
