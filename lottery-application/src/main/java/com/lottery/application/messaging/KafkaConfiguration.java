package com.lottery.application.messaging;

import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Topics and failure handling. A failed message is retried with exponential back-off (1 s, 2 s, 4 s), then moved
 * to {@code <topic>.DLT}. Malformed messages ({@link IllegalArgumentException}) go to the dead-letter topic at once.
 */
@Configuration(proxyBeanMethods = false)
public class KafkaConfiguration {

    private static final int PARTITIONS = 3;

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafka) {
        DeadLetterPublishingRecoverer deadLetters = new DeadLetterPublishingRecoverer(kafka, (record, failure) -> {
            boolean legacy = Topics.LEGACY_INVOICES.equals(record.topic())
                    || Topics.LEGACY_PARTICIPATIONS.equals(record.topic());
            return new TopicPartition(record.topic() + ".DLT", legacy ? -1 : record.partition());
        });
        // If the dead-letter write fails, the offset is not committed and the message is processed again.
        deadLetters.setFailIfSendResultIsError(true);
        ExponentialBackOff backOff = new ExponentialBackOff(1_000, 2);
        backOff.setMaxAttempts(3);
        DefaultErrorHandler handler = new DefaultErrorHandler(deadLetters, backOff);
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        handler.setCommitRecovered(true);
        return handler;
    }

    /** Dead-letter topics need at least as many partitions as their source topics. */
    @Bean
    KafkaAdmin.NewTopics lotteryTopics() {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(Topics.INVOICES).partitions(PARTITIONS).build(),
                TopicBuilder.name(Topics.INVOICES + ".DLT")
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(Topics.PARTICIPATIONS).partitions(PARTITIONS).build(),
                TopicBuilder.name(Topics.PARTICIPATIONS + ".DLT")
                        .partitions(PARTITIONS)
                        .build());
    }

    @Bean
    @ConditionalOnProperty(name = "lottery.kafka.legacy-topics-enabled", havingValue = "true")
    KafkaAdmin.NewTopics legacyLotteryTopics() {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(Topics.LEGACY_INVOICES).partitions(1).build(),
                TopicBuilder.name(Topics.LEGACY_INVOICES + ".DLT").partitions(1).build(),
                TopicBuilder.name(Topics.LEGACY_PARTICIPATIONS).partitions(1).build(),
                TopicBuilder.name(Topics.LEGACY_PARTICIPATIONS + ".DLT")
                        .partitions(1)
                        .build());
    }
}
