package com.lottery.application.mq;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.lottery.application.mq.producer.KafkaProducer;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Retries a failed message three times, one second apart, then moves it to {@code <topic>.DLT}.
 * Malformed messages ({@link IllegalArgumentException}) go to the dead-letter topic at once.
 * The dead-letter topics need at least as many partitions as their source topics.
 */
@Configuration
public class KafkaFailureConfiguration {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, Object> kafkaTemplate) {
        DeadLetterPublishingRecoverer deadLetters = new DeadLetterPublishingRecoverer(kafkaTemplate);
        deadLetters.setFailIfSendResultIsError(true);

        DefaultErrorHandler handler = new DefaultErrorHandler(deadLetters, new FixedBackOff(1000L, 3));
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        handler.setCommitRecovered(true);
        return handler;
    }

    @Bean
    public KafkaAdmin.NewTopics lotteryTopics() {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(KafkaProducer.TOPIC_INVOICE).partitions(3).build(),
                TopicBuilder.name(KafkaProducer.TOPIC_INVOICE + ".DLT").partitions(3).build(),
                TopicBuilder.name(KafkaProducer.TOPIC_ACTIVITY_PARTAKE).partitions(3).build(),
                TopicBuilder.name(KafkaProducer.TOPIC_ACTIVITY_PARTAKE + ".DLT").partitions(3).build());
    }
}
