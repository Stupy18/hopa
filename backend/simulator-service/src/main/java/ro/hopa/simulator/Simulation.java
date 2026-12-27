package ro.hopa.simulator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.random.RandomGenerator;
import ro.hopa.simulator.Geo.Point;
import ro.hopa.simulator.RoadGraph.Edge;
import ro.hopa.simulator.RoadGraph.Spot;

/** Cars driving through the city. Knows the hidden "real" potholes; the rest of the system does not. */
final class Simulation {
    private static final double CHANCE_TO_FEEL_POTHOLE = 0.8;
    /** Slammed doors, dropped phones, hard braking. */
    private static final double FALSE_ALARMS_PER_CAR_AND_SECOND = 0.0003;
    private static final double GPS_ERROR_METERS = 3;
    /** A phone sends its path in pieces of this length... */
    private static final double DRIVE_METERS = 600;
    /** ...or earlier when it has felt something, but only after leaving that place. */
    private static final double METERS_AFTER_BUMP = 30;
    /** Not every car feels it, so a few more than the three that the detector needs. */
    private static final int CARS_PER_PLACED_POTHOLE = 6;
    /** The detector believes in a repair after at least 8 cars. */
    private static final int CARS_PER_REPAIR = 14;
    private static final double SAME_PLACE_METERS = 30;

    record Bump(double lat, double lon, double severity, double speedKmh) {
    }

    /** What a phone would send: where it was, and what it felt there. */
    record Drive(String reporter, List<Point> points, List<Bump> bumps) {
    }

    /** What happened in one step: finished drives, and the places where a car felt something just now. */
    record Step(List<Drive> drives, List<Point> hits) {
    }

    record HiddenPothole(Point position, double severity) {
    }

    private record OnEdge(double meters, HiddenPothole pothole) {
    }

    private record RoadKey(long from, long to) {
    }

    private static final class Car {
        private final String name;
        private final double speedKmh;
        private Edge edge;
        private double meters;
        /** Roads to take next. When it is empty, the car drives around at random. */
        private final Queue<Edge> route = new ArrayDeque<>();
        /** The piece of path that has not been sent yet. */
        private List<Point> path = new ArrayList<>();
        private List<Bump> felt = new ArrayList<>();
        private double pathMeters;
        private double metersSinceBump;

        private Car(String name, double speedKmh, Edge edge, double meters) {
            this.name = name;
            this.speedKmh = speedKmh;
            this.edge = edge;
            this.meters = meters;
        }

        private Point position() {
            return edge.at(meters);
        }
    }

    private final RoadGraph roads;
    private final Random random;
    private final List<Car> cars = new ArrayList<>();
    // Read by the status request while the clock thread adds to it.
    private final List<HiddenPothole> hidden = new CopyOnWriteArrayList<>();
    private final Map<RoadKey, List<OnEdge>> hiddenByRoad = new HashMap<>();

    Simulation(RoadGraph roads, int carCount, int hiddenCount, Random random) {
        this.roads = roads;
        this.random = random;
        for (int i = 0; i < hiddenCount; i++) {
            Edge edge = roads.randomEdge(random);
            hide(new Spot(edge, random.nextDouble() * edge.meters()), random.nextDouble(1.8, 5));
        }
        for (int i = 1; i <= carCount; i++) {
            Edge edge = roads.randomEdge(random);
            cars.add(new Car("car-" + i, random.nextDouble(25, 50), edge, random.nextDouble() * edge.meters()));
        }
    }

    /** Adds a pothole to a road and sends some cars over it. Returns how many. */
    int place(Spot spot, double severity) {
        hide(spot, severity);
        return sendCars(spot, CARS_PER_PLACED_POTHOLE);
    }

    /** Fixes the road and sends cars over it. Returns how many. */
    int repair(Spot spot) {
        Point where = spot.position();
        List<HiddenPothole> fixed = hidden.stream()
                .filter(h -> Geo.meters(h.position(), where) <= SAME_PLACE_METERS)
                .toList();
        hidden.removeAll(fixed);
        hiddenByRoad.values().forEach(spots -> spots.removeIf(s -> fixed.contains(s.pothole())));
        return sendCars(spot, CARS_PER_REPAIR);
    }

    private int sendCars(Spot spot, int count) {
        List<Car> chosen = new ArrayList<>(cars);
        Collections.shuffle(chosen, random);
        chosen = chosen.subList(0, Math.min(count, chosen.size()));
        for (Car car : chosen) {
            Edge road = random.nextBoolean() ? spot.edge() : spot.edge().reversed();
            car.route.clear();
            car.route.addAll(roads.routeTo(road, random.nextDouble(150, 500), random));
            car.edge = car.route.remove();
            car.meters = 0;
            startNewPath(car);
        }
        return chosen.size();
    }

    private void hide(Spot spot, double severity) {
        Edge edge = spot.edge();
        double meters = spot.meters();
        HiddenPothole pothole = new HiddenPothole(spot.position(), severity);
        hidden.add(pothole);
        // Stored for both driving directions.
        long from = edge.from().id();
        long to = edge.to().id();
        hiddenByRoad.computeIfAbsent(new RoadKey(from, to), k -> new ArrayList<>())
                .add(new OnEdge(meters, pothole));
        hiddenByRoad.computeIfAbsent(new RoadKey(to, from), k -> new ArrayList<>())
                .add(new OnEdge(edge.meters() - meters, pothole));
    }

    /** Moves every car. */
    Step advance(double seconds) {
        Step step = new Step(new ArrayList<>(), new ArrayList<>());
        for (Car car : cars) {
            if (random.nextDouble() < FALSE_ALARMS_PER_CAR_AND_SECOND * seconds) {
                feel(car, car.position(), random.nextDouble(1.2, 2.5), 0, step);
            }
            drive(car, car.speedKmh / 3.6 * seconds, step);
        }
        return step;
    }

    private void drive(Car car, double meters, Step result) {
        if (car.path.isEmpty()) {
            startNewPath(car);
        }
        double left = meters;
        while (left > 0) {
            double step = Math.min(left, car.edge.meters() - car.meters);
            double end = car.meters + step;
            car.metersSinceBump += step;
            for (OnEdge spot : hiddenByRoad.getOrDefault(new RoadKey(car.edge.from().id(), car.edge.to().id()), List.of())) {
                boolean passed = spot.meters() >= car.meters && spot.meters() < end;
                if (passed && random.nextDouble() < CHANCE_TO_FEEL_POTHOLE) {
                    double severity = Math.max(1.2, spot.pothole().severity() + random.nextGaussian() * 0.3);
                    feel(car, spot.pothole().position(), severity, end - spot.meters(), result);
                }
            }
            car.meters = end;
            car.pathMeters += step;
            left -= step;
            boolean leftTheBump = !car.felt.isEmpty() && car.metersSinceBump >= METERS_AFTER_BUMP;
            if (car.pathMeters >= DRIVE_METERS || leftTheBump) {
                car.path.add(measured(car.position()));
                result.drives().add(new Drive(car.name, car.path, car.felt));
                startNewPath(car);
            }
            if (car.meters >= car.edge.meters()) {
                car.path.add(measured(car.edge.to().position()));
                car.edge = car.route.isEmpty() ? roads.next(car.edge, random) : car.route.remove();
                car.meters = 0;
            }
        }
    }

    private void startNewPath(Car car) {
        car.path = new ArrayList<>(List.of(measured(car.position())));
        car.felt = new ArrayList<>();
        car.pathMeters = 0;
        car.metersSinceBump = 0;
    }

    private void feel(Car car, Point where, double severity, double metersAgo, Step result) {
        Point measured = measured(where);
        car.felt.add(new Bump(measured.lat(), measured.lon(), severity, car.speedKmh));
        car.metersSinceBump = metersAgo;
        result.hits().add(where);
    }

    private Point measured(Point real) {
        return Geo.shift(real, random.nextGaussian() * GPS_ERROR_METERS, random.nextGaussian() * GPS_ERROR_METERS);
    }

    /** A new pothole at a random place on a road: three cars hit the same spot. */
    static List<Drive> randomPothole(RoadGraph roads, RandomGenerator random) {
        Edge edge = roads.randomEdge(random);
        Point where = edge.at(random.nextDouble() * edge.meters());
        double severity = random.nextDouble(1.5, 5);
        List<Drive> drives = new ArrayList<>();
        for (int car = 1; car <= 3; car++) {
            Point measured = Geo.shift(where, random.nextDouble(-2, 2), random.nextDouble(-2, 2));
            drives.add(new Drive("random-" + car, List.of(measured),
                    List.of(new Bump(measured.lat(), measured.lon(), severity, 40))));
        }
        return drives;
    }

    List<Point> carPositions() {
        return cars.stream().map(Car::position).toList();
    }

    int hiddenCount() {
        return hidden.size();
    }

    /** How many hidden potholes the system has discovered so far. */
    int countFound(List<Point> detected, double toleranceMeters) {
        return (int) hidden.stream()
                .filter(h -> detected.stream().anyMatch(d -> Geo.meters(h.position(), d) <= toleranceMeters))
                .count();
    }

    /** Potholes on the map that do not exist: false alarms, and repairs that were not noticed yet. */
    int countWrong(List<Point> detected) {
        return (int) detected.stream()
                .filter(d -> hidden.stream().noneMatch(h -> Geo.meters(h.position(), d) <= SAME_PLACE_METERS))
                .count();
    }
}
