package com.lottery.domain.support.ids.policy;

import com.lottery.domain.support.ids.IIdGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Snowflake ids: 41 bits of milliseconds since 2024-01-01, 10 bits of worker id, 12 bits of sequence.
 * <p>
 * Ids grow over time and stay unique across instances as long as each instance gets its own worker id
 * ({@code lottery.ids.worker-id}, 0 to 1023).
 */
@Component
public class SnowFlake implements IIdGenerator {

    private static final long EPOCH = 1_704_067_200_000L;
    private static final int WORKER_BITS = 10;
    private static final int SEQUENCE_BITS = 12;
    private static final long MAX_SEQUENCE = (1L << SEQUENCE_BITS) - 1;

    private final long workerId;
    private long lastMillis = -1;
    private long sequence;

    public SnowFlake(@Value("${lottery.ids.worker-id:0}") long workerId) {
        if (workerId < 0 || workerId >= 1L << WORKER_BITS) {
            throw new IllegalArgumentException("Worker id must be between 0 and 1023");
        }
        this.workerId = workerId;
    }

    @Override
    public synchronized long nextId() {
        long now = System.currentTimeMillis();
        if (now < lastMillis) {
            // The clock moved back: keep using the last timestamp rather than risk duplicates.
            now = lastMillis;
        }
        if (now == lastMillis) {
            sequence = (sequence + 1) & MAX_SEQUENCE;
            if (sequence == 0) {
                now = waitForNextMillis(now);
            }
        } else {
            sequence = 0;
        }
        lastMillis = now;
        return ((now - EPOCH) << (WORKER_BITS + SEQUENCE_BITS)) | (workerId << SEQUENCE_BITS) | sequence;
    }

    private static long waitForNextMillis(long current) {
        long now = System.currentTimeMillis();
        while (now <= current) {
            Thread.onSpinWait();
            now = System.currentTimeMillis();
        }
        return now;
    }
}
