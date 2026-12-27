package ro.hopa.simulator;

/** Small-distance geometry; precise enough inside one city. */
final class Geo {
    private static final double METERS_PER_DEGREE = 111_320;

    private Geo() {
    }

    record Point(double lat, double lon) {
    }

    static double meters(Point a, Point b) {
        double dLat = (b.lat() - a.lat()) * METERS_PER_DEGREE;
        double dLon = (b.lon() - a.lon()) * METERS_PER_DEGREE * Math.cos(Math.toRadians(a.lat()));
        return Math.hypot(dLat, dLon);
    }

    static Point between(Point a, Point b, double fraction) {
        return new Point(a.lat() + (b.lat() - a.lat()) * fraction, a.lon() + (b.lon() - a.lon()) * fraction);
    }

    /** How far along the line from a to b the closest point to p is, in meters. */
    static double metersAlong(Point a, Point b, Point p) {
        double shrink = Math.cos(Math.toRadians(a.lat()));
        double bx = (b.lon() - a.lon()) * shrink;
        double by = b.lat() - a.lat();
        double px = (p.lon() - a.lon()) * shrink;
        double py = p.lat() - a.lat();
        double fraction = (px * bx + py * by) / (bx * bx + by * by);
        return Math.clamp(fraction, 0.0, 1.0) * meters(a, b);
    }

    static Point shift(Point p, double metersNorth, double metersEast) {
        return new Point(
                p.lat() + metersNorth / METERS_PER_DEGREE,
                p.lon() + metersEast / (METERS_PER_DEGREE * Math.cos(Math.toRadians(p.lat()))));
    }
}
