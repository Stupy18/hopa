package ro.hopa.roadmap;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.stereotype.Component;
import ro.hopa.contracts.PotholeEvent;
import ro.hopa.contracts.Topics;

/** potholes.detected -> own table (for queries) + Redis (for the open maps). */
@Component
public class PotholeListener {
    private static final Logger log = LoggerFactory.getLogger(PotholeListener.class);

    private final PotholeRepository potholes;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public PotholeListener(PotholeRepository potholes, StringRedisTemplate redis, ObjectMapper json) {
        this.potholes = potholes;
        this.redis = redis;
        this.json = json;
    }

    @KafkaListener(topics = Topics.POTHOLES, groupId = "roadmap", concurrency = "3")
    public void onPothole(String message) throws JsonProcessingException {
        PotholeEvent pothole;
        try {
            pothole = json.readValue(message, PotholeEvent.class);
        } catch (JsonProcessingException e) {
            log.warn("Skipping a pothole event that is not valid JSON: {}", e.getOriginalMessage());
            return;
        }
        if (potholes.save(pothole)) {
            redis.convertAndSend(Topics.LIVE_CHANNEL,
                    json.writeValueAsString(Map.of("type", "pothole", "data", pothole)));
        }
    }

    @Configuration
    static class TopicConfig {
        @Bean
        NewTopic potholesTopic() {
            return TopicBuilder.name(Topics.POTHOLES).partitions(3).replicas(1).build();
        }
    }
}
