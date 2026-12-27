package ro.hopa.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ro.hopa.contracts.DriveEvent;
import ro.hopa.contracts.DriveEvent.Bump;
import ro.hopa.contracts.DriveEvent.Point;

class SpotTest {
    private static final Instant NOW = Instant.parse("2026-12-27T14:00:00Z");
    private static final Bump BUMP = new Bump(46.7694, 23.5899, 4, 40);

    private static Spot confirmed() {
        return Spot.firstHit(BUMP, "a", NOW).hit(BUMP, "b", NOW).hit(BUMP, "c", NOW);
    }

    private static Spot missed(Spot spot, int times) {
        for (int i = 0; i < times; i++) {
            spot = spot.miss(NOW);
        }
        return spot;
    }

    @Test
    void needsThreeDifferentCars() {
        Spot sameCar = Spot.firstHit(BUMP, "a", NOW).hit(BUMP, "a", NOW).hit(BUMP, "a", NOW);
        assertEquals(Spot.Status.CANDIDATE, sameCar.status());
        assertEquals(Spot.Status.ACTIVE, confirmed().status());
    }

    @Test
    void forgetsAFalseAlarm() {
        assertNull(missed(Spot.firstHit(BUMP, "a", NOW), 19));
    }

    @Test
    void noticesARepairAndThatThePotholeCameBack() {
        Spot repaired = missed(confirmed(), 8);
        assertEquals(Spot.Status.REPAIRED, repaired.status());
        assertEquals(1, repaired.timesRepaired());

        Spot back = missed(repaired, 100).hit(BUMP, "x", NOW).hit(BUMP, "y", NOW).hit(BUMP, "z", NOW);
        assertEquals(Spot.Status.ACTIVE, back.status());
        assertEquals(repaired.id(), back.id());
    }

    @Test
    void oneFalseAlarmDoesNotBringARepairedPotholeBack() {
        Spot repaired = missed(confirmed(), 8);
        Spot later = missed(repaired.hit(BUMP, "x", NOW), 30).hit(BUMP, "y", NOW);
        assertEquals(Spot.Status.REPAIRED, later.status());
    }

    @Test
    void waitsLongerWhenFewCarsFeelIt() {
        Spot rare = Spot.firstHit(BUMP, "a", NOW);
        for (int i = 0; i < 40; i++) {
            rare = missed(rare, 3).hit(BUMP, "car-" + i, NOW);
        }
        assertEquals(Spot.Status.ACTIVE, rare.status());
        assertTrue(rare.missesThatMeanRepaired() > 30);
    }

    @Test
    void aDriveCountsForThePlacesOnItsPathOnly() {
        Spot spot = confirmed();
        assertEquals(1, DriveMatcher.match(drive(46.7694), List.of(spot)).changed().size());
        assertEquals(0, DriveMatcher.match(drive(46.7697), List.of(spot)).changed().size());
    }

    private static DriveEvent drive(double lat) {
        List<Point> path = List.of(new Point(lat, 23.588), new Point(lat, 23.592));
        return new DriveEvent(UUID.randomUUID(), "a", path, List.of(), NOW);
    }
}
