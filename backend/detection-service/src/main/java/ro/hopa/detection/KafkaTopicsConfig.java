package ro.hopa.detection;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import ro.hopa.contracts.Topics;

/** Created at startup if they do not exist yet. */
@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic drivesTopic() {
        return TopicBuilder.name(Topics.DRIVES).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic potholesTopic() {
        return TopicBuilder.name(Topics.POTHOLES).partitions(3).replicas(1).build();
    }
}
