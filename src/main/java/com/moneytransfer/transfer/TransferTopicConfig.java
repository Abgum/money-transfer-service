package com.moneytransfer.transfer;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
class TransferTopicConfig {

    /**
     * The partition count is the upper limit for consumers working in parallel within one consumer group.
     * The message key is the sending customer, so one customer's events always go to the same partition, in order.
     */
    @Bean
    NewTopic transferCompletedTopic(@Value("${app.kafka.partitions}") int partitions,
                                    @Value("${app.kafka.replication-factor}") short replicationFactor) {
        return TopicBuilder.name(TransferCompletedEvent.TOPIC)
                .partitions(partitions)
                .replicas(replicationFactor)
                .build();
    }
}
