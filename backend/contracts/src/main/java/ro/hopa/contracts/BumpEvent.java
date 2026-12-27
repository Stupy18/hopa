package ro.hopa.contracts;

import java.time.Instant;
import java.util.UUID;

/** One jolt felt by one car. Severity is the peak vertical acceleration in g. */
public record BumpEvent(
        UUID id,
        String reporter,
        double lat,
        double lon,
        double severity,
        double speedKmh,
        Instant occurredAt) {
}
