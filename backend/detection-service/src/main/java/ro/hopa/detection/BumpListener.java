package ro.hopa.detection;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import ro.hopa.contracts.BumpEvent;
import ro.hopa.contracts.PotholeEvent;
import ro.hopa.contracts.Topics;

/**
 * bumps.raw -> detector -> potholes.detected.
 *
 * Kafka may deliver a bump twice (at-least-once). That is fine: the detector stores each bump id
 * only once, and for a repeated bump it returns the pothole again, so an event that was lost
 * between the database commit and Kafka is sent on the retry.
 */
@Component
public class BumpListener {
    private static final Logger log = LoggerFactory.getLogger(BumpListener.class);

    private final PotholeDetector detector;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;

    public BumpListener(PotholeDetector detector, KafkaTemplate<String, String> kafka, ObjectMapper json) {
        this.detector = detector;
        this.kafka = kafka;
        this.json = json;
    }

    @KafkaListener(topics = Topics.BUMPS, groupId = "detection", concurrency = "3")
    public void onBump(String message) throws Exception {
        BumpEvent bump;
        try {
            bump = json.readValue(message, BumpEvent.class);
        } catch (JsonProcessingException e) {
            log.warn("Skipping a bump that is not valid JSON: {}", e.getOriginalMessage());
            return;
        }
        Optional<PotholeEvent> changed = detector.handle(bump);
        if (changed.isPresent()) {
            PotholeEvent pothole = changed.get();
            // get() waits for Kafka: if sending fails, this bump is read again.
            kafka.send(Topics.POTHOLES, pothole.id().toString(), json.writeValueAsString(pothole)).get();
        }
    }
}
