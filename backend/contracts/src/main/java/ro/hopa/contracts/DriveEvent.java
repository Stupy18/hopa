package ro.hopa.contracts;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A short piece of road that one car has driven, with everything it felt on the way. The road without
 * bumps is just as important: it proves that there is no pothole there.
 */
public record DriveEvent(
        UUID id,
        String reporter,
        List<Point> points,
        List<Bump> bumps,
        Instant drivenAt) {

    public record Point(double lat, double lon) {
    }

    /** Severity is the peak vertical acceleration in g. */
    public record Bump(double lat, double lon, double severity, double speedKmh) {
    }
}
