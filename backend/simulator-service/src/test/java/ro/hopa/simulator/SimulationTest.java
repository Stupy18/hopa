package ro.hopa.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ro.hopa.simulator.Geo.Point;
import ro.hopa.simulator.RoadGraph.Node;

class SimulationTest {

    /** A chessboard of streets, 100 m apart. */
    static RoadGraph grid(int size) {
        Point corner = new Point(46.76, 23.57);
        List<List<Node>> streets = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            List<Node> eastWest = new ArrayList<>();
            List<Node> northSouth = new ArrayList<>();
            for (int j = 0; j < size; j++) {
                eastWest.add(new Node(i * 1000L + j, Geo.shift(corner, i * 100, j * 100)));
                northSouth.add(new Node(j * 1000L + i, Geo.shift(corner, j * 100, i * 100)));
            }
            streets.add(eastWest);
            streets.add(northSouth);
        }
        return RoadGraph.of(streets);
    }

    @Test
    void countsEveryRoadOnce() {
        assertEquals(2 * 10 * 0.9, grid(10).kilometers(), 0.05);
    }

    @Test
    void keepsOnlyTheLargestConnectedPart() {
        Point far = new Point(46.70, 23.50);
        List<Node> island = List.of(new Node(-1, far), new Node(-2, Geo.shift(far, 50, 0)));
        List<Node> longer = List.of(new Node(1, new Point(46.76, 23.57)), new Node(2, new Point(46.77, 23.57)),
                new Node(3, new Point(46.78, 23.57)));
        assertEquals(Geo.meters(new Point(46.76, 23.57), new Point(46.78, 23.57)) / 1000,
                RoadGraph.of(List.of(island, longer)).kilometers(), 0.001);
    }

    private static List<Simulation.Drive> run(Simulation simulation, int seconds) {
        List<Simulation.Drive> drives = new ArrayList<>();
        for (int i = 0; i < seconds; i++) {
            drives.addAll(simulation.advance(1).drives());
        }
        return drives;
    }

    private static List<Point> bumps(List<Simulation.Drive> drives) {
        return drives.stream().flatMap(d -> d.bumps().stream()).map(b -> new Point(b.lat(), b.lon())).toList();
    }

    private static long carsThatFelt(List<Simulation.Drive> drives, Point place) {
        return drives.stream()
                .filter(d -> bumps(List.of(d)).stream().anyMatch(b -> Geo.meters(b, place) < 15))
                .map(Simulation.Drive::reporter).distinct().count();
    }

    @Test
    void carsFeelTheHiddenPotholesCloseToWhereTheyAre() {
        Simulation simulation = new Simulation(grid(10), 50, 10, new Random(1));
        assertEquals(10, simulation.countFound(bumps(run(simulation, 400)), 15));
    }

    @Test
    void sendsThePathInShortPiecesThatFitTogether() {
        List<Simulation.Drive> drives = run(new Simulation(grid(10), 1, 0, new Random(1)), 600);
        assertTrue(drives.size() >= 5);
        for (int i = 1; i < drives.size(); i++) {
            Point end = drives.get(i - 1).points().getLast();
            Point start = drives.get(i).points().getFirst();
            assertTrue(Geo.meters(end, start) < 25, "gap between two pieces");
        }
    }

    @Test
    void nobodyFeelsARepairedPothole() {
        RoadGraph roads = grid(10);
        Simulation simulation = new Simulation(roads, 20, 0, new Random(3));
        RoadGraph.Spot spot = roads.nearest(Geo.shift(new Point(46.76, 23.57), 400, 450));
        simulation.place(spot, 4);
        assertTrue(carsThatFelt(run(simulation, 200), spot.position()) >= 3);
        run(simulation, 200); // sends what the cars still remember
        assertEquals(14, simulation.repair(spot));
        assertEquals(0, simulation.hiddenCount());
        assertEquals(0, carsThatFelt(run(simulation, 300), spot.position()));
    }

    @Test
    void aShakenPhoneMakesAPotholeThatOtherCarsConfirm() {
        for (int seed = 0; seed < 30; seed++) {
            Simulation simulation = new Simulation(grid(10), 50, 0, new Random(seed));
            UUID phone = UUID.randomUUID();
            assertEquals("Phone 1", simulation.ride(phone, 0).name());
            run(simulation, 20);
            Point where = simulation.shake(phone, 4, 20_000);
            assertEquals(1, simulation.hiddenCount());
            assertNull(simulation.shake(phone, 4, 20_500)); // the same shake, still going on
            assertTrue(carsThatFelt(run(simulation, 150), where) >= 3, "seed " + seed);
        }
    }

    @Test
    void aSilentPhoneLeavesItsCar() {
        Simulation simulation = new Simulation(grid(10), 1, 0, new Random(1));
        UUID first = UUID.randomUUID();
        simulation.ride(first, 0);
        assertNull(simulation.ride(UUID.randomUUID(), 5_000)); // the only car is taken
        assertEquals("Phone 2", simulation.ride(UUID.randomUUID(), 30_000).name());
        assertNull(simulation.shake(first, 4, 30_000));
    }

    @Test
    void findsTheClosestPlaceOnAStreet() {
        RoadGraph roads = grid(5);
        Point onStreet = Geo.shift(new Point(46.76, 23.57), 100, 40);
        Point besideIt = Geo.shift(onStreet, 12, 0);
        assertEquals(0, Geo.meters(onStreet, roads.nearest(besideIt).position()), 0.5);
    }

    @Test
    void sendsCarsOverAPlacedPothole() {
        RoadGraph roads = grid(10);
        for (int seed = 0; seed < 50; seed++) {
            Simulation simulation = new Simulation(roads, 10, 0, new Random(seed));
            RoadGraph.Spot spot = roads.nearest(Geo.shift(new Point(46.76, 23.57), 400, 430));
            assertEquals(6, simulation.place(spot, 4));
            long cars = carsThatFelt(run(simulation, 150), spot.position());
            assertTrue(cars >= 2, "only " + cars + " cars with seed " + seed);
        }
    }

    @Test
    void aRandomPotholeIsReportedByThreeCars() {
        List<Simulation.Drive> drives = Simulation.randomPothole(grid(5), new Random(1));
        assertEquals(3, drives.stream().map(Simulation.Drive::reporter).distinct().count());
    }

    @Test
    void readsAnOpenStreetMapAnswer() throws Exception {
        String answer = """
                {"elements":[{"type":"way","id":7,"nodes":[1,2],
                 "geometry":[{"lat":46.76,"lon":23.57},{"lat":46.77,"lon":23.57}]}]}
                """;
        RoadGraph roads = OverpassParser.parse(answer.getBytes(StandardCharsets.UTF_8), new ObjectMapper());
        assertEquals(1.11, roads.kilometers(), 0.01);
    }
}
