package ro.hopa.detection;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import ro.hopa.contracts.DriveEvent.Bump;

/**
 * A place where at least one car felt something, and the rules that decide what it is.
 *
 * <pre>
 *             3 cars, 20% of all          no car feels it any more
 *  CANDIDATE ------------------> ACTIVE --------------------------> REPAIRED
 *      |                            ^                                  |
 *      | 20 cars, not enough hits   |      3 cars, 20% of all          |
 *      v                            +----------------------------------+
 *   deleted
 * </pre>
 *
 * Everything is counted in cars, not in time, so it works on busy and on quiet streets.
 */
record Spot(
        UUID id,
        double lat,
        double lon,
        double severity,
        Status status,
        int hits,
        int passes,
        int missesInARow,
        List<String> reporters,
        int timesRepaired,
        Instant firstSeen,
        Instant lastSeen,
        Instant changedAt,
        long version) {

    enum Status { CANDIDATE, ACTIVE, REPAIRED }

    /** One car alone may be wrong. */
    private static final int MIN_REPORTERS = 3;
    /** Low, because cars from a crossing street also count as passes. False alarms are far below 1%. */
    private static final double MIN_HIT_RATE = 0.2;
    /** After this many cars, a place that is still not confirmed was a false alarm. */
    private static final int PATIENCE = 20;
    /** Position and severity follow the last hits, because potholes grow. */
    private static final int AVERAGE_OVER = 50;
    /** How unlikely a series of misses must be before we believe in a repair. */
    private static final double REPAIR_DOUBT = 1e-5;
    private static final int MIN_MISSES_FOR_REPAIR = 8;
    private static final int MAX_MISSES_FOR_REPAIR = 60;

    static Spot firstHit(Bump bump, String reporter, Instant at) {
        return new Spot(UUID.randomUUID(), bump.lat(), bump.lon(), bump.severity(), Status.CANDIDATE,
                1, 1, 0, List.of(reporter), 0, at, at, at, 1);
    }

    /** A car drove here and felt it. */
    Spot hit(Bump bump, String reporter, Instant at) {
        int newHits = hits + 1;
        int newPasses = passes + 1;
        double weight = 1.0 / Math.min(newHits, AVERAGE_OVER);
        // Three names are enough to prove three cars, so no more are kept.
        List<String> names = reporters.contains(reporter) || reporters.size() >= MIN_REPORTERS
                ? reporters
                : Stream.concat(reporters.stream(), Stream.of(reporter)).toList();
        boolean confirmed = status != Status.ACTIVE
                && names.size() >= MIN_REPORTERS
                && newHits >= MIN_HIT_RATE * newPasses;
        return new Spot(id,
                lat + (bump.lat() - lat) * weight,
                lon + (bump.lon() - lon) * weight,
                severity + (bump.severity() - severity) * weight,
                confirmed ? Status.ACTIVE : status,
                newHits, newPasses, 0, names, timesRepaired,
                firstSeen, at, confirmed ? at : changedAt, version + 1);
    }

    /** A car drove here and felt nothing. Returns null when the spot was only a false alarm. */
    Spot miss(Instant at) {
        return switch (status) {
            case CANDIDATE -> passes + 1 >= PATIENCE ? null : counted(hits, passes + 1, reporters);
            // Without a new hit there is nothing to count: a repaired road is expected to be quiet.
            case REPAIRED -> passes == 0 ? this
                    : passes + 1 >= PATIENCE ? counted(0, 0, List.of())
                    : counted(hits, passes + 1, reporters);
            case ACTIVE -> missesInARow + 1 >= missesThatMeanRepaired()
                    ? new Spot(id, lat, lon, severity, Status.REPAIRED, 0, 0, 0, List.of(), timesRepaired + 1,
                            firstSeen, lastSeen, at, version + 1)
                    : new Spot(id, lat, lon, severity, status, hits, passes + 1, missesInARow + 1, reporters,
                            timesRepaired, firstSeen, lastSeen, changedAt, version + 1);
        };
    }

    private Spot counted(int newHits, int newPasses, List<String> names) {
        return new Spot(id, lat, lon, severity, status, newHits, newPasses, 0, names, timesRepaired,
                firstSeen, lastSeen, changedAt, version + 1);
    }

    /**
     * If usually 80% of the cars feel it, 8 misses in a row are already a clear sign. If only 25% do,
     * it takes about 40.
     */
    int missesThatMeanRepaired() {
        // The +2 and +3 keep the estimate careful while there are only a few cars.
        double usualRate = (hits + 2.0) / (passes - missesInARow + 3.0);
        double misses = Math.ceil(Math.log(REPAIR_DOUBT) / Math.log(1 - Math.min(usualRate, 0.99)));
        return (int) Math.clamp(misses, MIN_MISSES_FOR_REPAIR, MAX_MISSES_FOR_REPAIR);
    }
}
