package ro.hopa.detection;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import ro.hopa.contracts.DriveEvent;
import ro.hopa.contracts.PotholeEvent;
import ro.hopa.contracts.Topics;

/**
 * drives.raw -> detector -> potholes.detected.
 *
 * Kafka may deliver a drive twice (at-least-once). The detector counts it only once, but repeats its
 * news, so an event that was lost between the database commit and Kafka is sent on the retry.
 */
@Component
public class DriveListener {
    private static final Logger log = LoggerFactory.getLogger(DriveListener.class);

    private final PotholeDetector detector;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;

    public DriveListener(PotholeDetector detector, KafkaTemplate<String, String> kafka, ObjectMapper json) {
        this.detector = detector;
        this.kafka = kafka;
        this.json = json;
    }

    @KafkaListener(topics = Topics.DRIVES, groupId = "detection", concurrency = "3")
    public void onDrive(String message) throws Exception {
        DriveEvent drive;
        try {
            drive = json.readValue(message, DriveEvent.class);
        } catch (JsonProcessingException e) {
            log.warn("Skipping a drive that is not valid JSON: {}", e.getOriginalMessage());
            return;
        }
        for (PotholeEvent pothole : detector.handle(drive)) {
            // get() waits for Kafka: if sending fails, this drive is read again.
            kafka.send(Topics.POTHOLES, pothole.id().toString(), json.writeValueAsString(pothole)).get();
        }
    }
}
