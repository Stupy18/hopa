package ro.hopa.detection;

import java.util.List;
import ro.hopa.contracts.DriveEvent.Point;

/** Distances in meters; precise enough inside one city. */
final class Geometry {
    private static final double METERS_PER_DEGREE = 111_320;

    private Geometry() {
    }

    static double meters(double lat1, double lon1, double lat2, double lon2) {
        double shrink = Math.cos(Math.toRadians(lat1));
        return Math.hypot((lat2 - lat1) * METERS_PER_DEGREE, (lon2 - lon1) * METERS_PER_DEGREE * shrink);
    }

    /** Shortest distance from a place to a driven path. */
    static double metersToPath(double lat, double lon, List<Point> path) {
        double best = Double.MAX_VALUE;
        for (int i = 1; i < path.size(); i++) {
            Point a = path.get(i - 1);
            Point b = path.get(i);
            double shrink = Math.cos(Math.toRadians(lat));
            double bx = (b.lon() - a.lon()) * shrink;
            double by = b.lat() - a.lat();
            double px = (lon - a.lon()) * shrink;
            double py = lat - a.lat();
            double length = bx * bx + by * by;
            double t = length == 0 ? 0 : Math.clamp((px * bx + py * by) / length, 0.0, 1.0);
            best = Math.min(best, meters(lat, lon, a.lat() + t * by, a.lon() + t * (b.lon() - a.lon())));
        }
        return best;
    }
}
