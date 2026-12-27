package ro.hopa.detection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ro.hopa.contracts.DriveEvent;
import ro.hopa.contracts.DriveEvent.Bump;

/** Compares one drive with the known spots around it. Plain logic: no database, no Kafka. */
final class DriveMatcher {
    /** Two bumps closer than this are the same pothole. GPS is only this precise. */
    static final double SAME_SPOT_METERS = 15;
    /** A car this close to a spot has driven over it. */
    private static final double DRIVEN_OVER_METERS = 10;
    private static final double MIN_SEVERITY = 1.2;

    /** What to store, what to forget and what to tell the other services. */
    record Result(List<Spot> changed, List<UUID> deleted, List<Spot> news) {
    }

    private DriveMatcher() {
    }

    static Result match(DriveEvent drive, Collection<Spot> nearby) {
        Map<UUID, Spot> spots = new LinkedHashMap<>();
        nearby.forEach(spot -> spots.put(spot.id(), spot));

        Set<UUID> felt = new HashSet<>();
        for (Bump bump : drive.bumps()) {
            if (bump.severity() < MIN_SEVERITY) {
                continue;
            }
            Spot closest = closest(bump, spots.values());
            if (closest == null) {
                Spot first = Spot.firstHit(bump, drive.reporter(), drive.drivenAt());
                spots.put(first.id(), first);
                felt.add(first.id());
            } else if (felt.add(closest.id())) { // one car counts once, even with two wheels
                spots.put(closest.id(), closest.hit(bump, drive.reporter(), drive.drivenAt()));
            }
        }

        List<Spot> changed = new ArrayList<>();
        List<UUID> deleted = new ArrayList<>();
        List<Spot> news = new ArrayList<>();
        felt.forEach(id -> changed.add(spots.get(id)));
        for (Spot before : nearby) {
            if (felt.contains(before.id())
                    || Geometry.metersToPath(before.lat(), before.lon(), drive.points()) > DRIVEN_OVER_METERS) {
                continue;
            }
            Spot after = before.miss(drive.drivenAt());
            if (after == null) {
                deleted.add(before.id());
            } else if (after != before) {
                changed.add(after);
                if (after.status() != before.status()) {
                    news.add(after);
                }
            }
        }
        // Candidates are our own business. A plain miss is not worth a message either.
        felt.stream().map(spots::get).filter(s -> s.status() != Spot.Status.CANDIDATE).forEach(news::add);
        return new Result(changed, deleted, news);
    }

    private static Spot closest(Bump bump, Collection<Spot> spots) {
        return spots.stream()
                .filter(s -> distance(bump, s) <= SAME_SPOT_METERS)
                .min(Comparator.comparingDouble(s -> distance(bump, s)))
                .orElse(null);
    }

    private static double distance(Bump bump, Spot spot) {
        return Geometry.meters(bump.lat(), bump.lon(), spot.lat(), spot.lon());
    }
}
