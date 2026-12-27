package ro.hopa.contracts;

import java.time.Instant;
import java.util.UUID;

/**
 * The complete current state of a pothole, so consumers can simply upsert it.
 *
 * @param reports       cars that felt it, since it appeared or came back
 * @param passes        cars that drove over this place in the same time
 * @param timesRepaired how often it has disappeared
 * @param changedAt     when it became ACTIVE or REPAIRED
 * @param version       grows with every change; an event with a lower version is old
 */
public record PotholeEvent(
        UUID id,
        double lat,
        double lon,
        double severity,
        Status status,
        int reports,
        int passes,
        int timesRepaired,
        Instant firstSeen,
        Instant lastSeen,
        Instant changedAt,
        long version) {

    public enum Status { ACTIVE, REPAIRED }
}
