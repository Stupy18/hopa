package ro.hopa.detection;

import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.hopa.contracts.DriveEvent;
import ro.hopa.contracts.DriveEvent.Bump;
import ro.hopa.contracts.GeoCell;
import ro.hopa.contracts.PotholeEvent;

/** Loads the spots around a drive, lets {@link DriveMatcher} decide, and stores the result. */
@Service
public class PotholeDetector {
    private final SpotRepository spots;

    public PotholeDetector(SpotRepository spots) {
        this.spots = spots;
    }

    /** Returns the potholes that the other services should hear about. */
    @Transactional
    public List<PotholeEvent> handle(DriveEvent drive) {
        // Two drives at the same time must not both create a spot for the same place.
        SortedSet<String> cells = new TreeSet<>();
        for (Bump bump : drive.bumps()) {
            cells.addAll(GeoCell.around(bump.lat(), bump.lon(), DriveMatcher.SAME_SPOT_METERS));
        }
        spots.lock(cells);

        List<Spot> nearby = spots.findNear(drive);
        if (nearby.isEmpty() && drive.bumps().isEmpty()) {
            return List.of(); // a good road with no history: nothing to do, also not the second time
        }
        if (!spots.markHandled(drive.id())) {
            // Kafka delivered it twice. Count nothing, but repeat the news in case it was lost.
            return nearby.stream().filter(s -> s.status() != Spot.Status.CANDIDATE).map(PotholeDetector::toEvent).toList();
        }
        DriveMatcher.Result result = DriveMatcher.match(drive, nearby);
        result.changed().forEach(spots::save);
        result.deleted().forEach(spots::delete);
        return result.news().stream().map(PotholeDetector::toEvent).toList();
    }

    @Transactional
    public void deleteAll() {
        spots.deleteAll();
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void cleanUp() {
        spots.forgetOldDrives();
    }

    private static PotholeEvent toEvent(Spot s) {
        return new PotholeEvent(s.id(), s.lat(), s.lon(), s.severity(),
                PotholeEvent.Status.valueOf(s.status().name()),
                s.hits(), s.passes(), s.timesRepaired(), s.firstSeen(), s.lastSeen(), s.changedAt(), s.version());
    }
}
