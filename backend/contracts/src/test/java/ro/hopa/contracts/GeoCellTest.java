package ro.hopa.contracts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GeoCellTest {

    @Test
    void nearbyPointsShareACell() {
        assertEquals(GeoCell.of(46.76941, 23.58991), GeoCell.of(46.76945, 23.58995));
    }

    @Test
    void pointsOnBothSidesOfABorderShareALockCell() {
        double lat = 46.7694;
        double west = 23.58999;
        double east = 23.59001;
        assertNotEquals(GeoCell.of(lat, west), GeoCell.of(lat, east));

        var shared = GeoCell.around(lat, west, 15);
        shared.retainAll(GeoCell.around(lat, east, 15));
        assertTrue(shared.contains(GeoCell.of(lat, west)));
        assertTrue(shared.contains(GeoCell.of(lat, east)));
    }
}
