package ro.hopa.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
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

    @Test
    void carsFeelTheHiddenPotholesCloseToWhereTheyAre() {
        Simulation simulation = new Simulation(grid(10), 50, 10, new Random(1));
        List<Simulation.Bump> bumps = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            bumps.addAll(simulation.advance(1));
        }
        List<Point> places = bumps.stream().map(b -> new Point(b.lat(), b.lon())).toList();
        assertEquals(10, simulation.countFound(places, 15));
        assertTrue(bumps.stream().map(Simulation.Bump::reporter).distinct().count() > 30);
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
            List<Simulation.Bump> hits = new ArrayList<>();
            for (int i = 0; i < 120; i++) {
                hits.addAll(simulation.advance(1));
            }
            long cars = hits.stream()
                    .filter(b -> Geo.meters(new Point(b.lat(), b.lon()), spot.position()) < 15)
                    .map(Simulation.Bump::reporter).distinct().count();
            assertTrue(cars >= 2, "only " + cars + " cars with seed " + seed);
        }
    }

    @Test
    void aRandomPotholeIsReportedByThreeCars() {
        List<Simulation.Bump> bumps = Simulation.randomPothole(grid(5), new Random(1));
        assertEquals(3, bumps.stream().map(Simulation.Bump::reporter).distinct().count());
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
