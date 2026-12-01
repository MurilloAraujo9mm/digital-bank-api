package com.digitalbank.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration(proxyBeanMethods = false)
public class KafkaConfig {

    private static final int PARTITIONS = 3;

    @Bean
    NewTopic transferCompletedTopic(@Value("${app.kafka.topics.transfer-completed}") String topic) {
        return TopicBuilder.name(topic).partitions(PARTITIONS).build();
    }
}
