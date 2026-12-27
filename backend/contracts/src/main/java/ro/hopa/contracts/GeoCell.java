package ro.hopa.contracts;

import java.util.SortedSet;
import java.util.TreeSet;

/**
 * A simple map grid of 0.001 degrees (about 111 x 76 m in Cluj).
 * The cell is the Kafka key, so bumps from the same street corner stay in order.
 */
public final class GeoCell {
    private static final double SIZE = 0.001;
    private static final double METERS_PER_DEGREE_LAT = 111_320;

    private GeoCell() {
    }

    public static String of(double lat, double lon) {
        return (long) Math.floor(lat / SIZE) + ":" + (long) Math.floor(lon / SIZE);
    }

    /**
     * All cells touched by a square around the point, sorted. Two points closer than the radius
     * always share at least one cell, which is what makes them safe to use as lock names.
     * Only valid for a radius smaller than a cell.
     */
    public static SortedSet<String> around(double lat, double lon, double radiusMeters) {
        double dLat = radiusMeters / METERS_PER_DEGREE_LAT;
        double dLon = dLat / Math.cos(Math.toRadians(lat));
        SortedSet<String> cells = new TreeSet<>();
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                cells.add(of(lat + i * dLat, lon + j * dLon));
            }
        }
        return cells;
    }
}
