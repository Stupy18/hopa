package ro.hopa.contracts;

import java.time.Instant;
import java.util.UUID;

/** The complete current state of a pothole, so consumers can simply upsert it. */
public record PotholeEvent(
        UUID id,
        double lat,
        double lon,
        double severity,
        int reports,
        Instant firstSeen,
        Instant lastSeen) {
}
