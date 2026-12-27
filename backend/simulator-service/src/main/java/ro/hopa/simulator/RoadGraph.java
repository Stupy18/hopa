package ro.hopa.simulator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;
import ro.hopa.simulator.Geo.Point;

/** The street network: crossings and the pieces of road between them. One-way streets are ignored. */
final class RoadGraph {

    record Node(long id, Point position) {
    }

    record Edge(Node from, Node to, double meters) {
        Point at(double metersFromStart) {
            return Geo.between(from.position(), to.position(), Math.clamp(metersFromStart / meters, 0.0, 1.0));
        }

        Edge reversed() {
            return new Edge(to, from, meters);
        }
    }

    /** A place on a road. */
    record Spot(Edge edge, double meters) {
        Point position() {
            return edge.at(meters);
        }
    }

    private final Map<Long, List<Edge>> outgoing;
    private final List<Edge> edges;
    private final double[] lengthUpTo;

    private RoadGraph(Map<Long, List<Edge>> outgoing) {
        this.outgoing = outgoing;
        this.edges = outgoing.values().stream().flatMap(Collection::stream).toList();
        this.lengthUpTo = new double[edges.size()];
        double sum = 0;
        for (int i = 0; i < edges.size(); i++) {
            sum += edges.get(i).meters();
            lengthUpTo[i] = sum;
        }
    }

    /** Each street is a list of neighbouring points. Keeps only the largest connected part. */
    static RoadGraph of(List<List<Node>> streets) {
        Map<Long, List<Edge>> all = new HashMap<>();
        for (List<Node> street : streets) {
            for (int i = 1; i < street.size(); i++) {
                Node a = street.get(i - 1);
                Node b = street.get(i);
                double meters = Geo.meters(a.position(), b.position());
                if (meters > 0.1) {
                    all.computeIfAbsent(a.id(), k -> new ArrayList<>()).add(new Edge(a, b, meters));
                    all.computeIfAbsent(b.id(), k -> new ArrayList<>()).add(new Edge(b, a, meters));
                }
            }
        }
        if (all.isEmpty()) {
            throw new IllegalArgumentException("No streets");
        }
        all.keySet().retainAll(largestPart(all));
        return new RoadGraph(all);
    }

    private static Set<Long> largestPart(Map<Long, List<Edge>> all) {
        Set<Long> seen = new HashSet<>();
        Set<Long> largest = Set.of();
        for (Long start : all.keySet()) {
            if (!seen.add(start)) {
                continue;
            }
            Set<Long> part = new HashSet<>(Set.of(start));
            ArrayDeque<Long> todo = new ArrayDeque<>(part);
            while (!todo.isEmpty()) {
                for (Edge edge : all.get(todo.pop())) {
                    if (seen.add(edge.to().id())) {
                        part.add(edge.to().id());
                        todo.push(edge.to().id());
                    }
                }
            }
            if (part.size() > largest.size()) {
                largest = part;
            }
        }
        return largest;
    }

    /** Long roads are picked more often, so points are spread evenly over the network. */
    Edge randomEdge(RandomGenerator random) {
        double target = random.nextDouble() * lengthUpTo[lengthUpTo.length - 1];
        int index = Arrays.binarySearch(lengthUpTo, target);
        return edges.get(Math.min(index >= 0 ? index : -index - 1, edges.size() - 1));
    }

    /** Where a car goes at a crossing: anywhere but back, unless it is a dead end. */
    Edge next(Edge current, RandomGenerator random) {
        List<Edge> options = outgoing.get(current.to().id());
        List<Edge> forward = options.stream().filter(e -> e.to().id() != current.from().id()).toList();
        List<Edge> choice = forward.isEmpty() ? options : forward;
        return choice.get(random.nextInt(choice.size()));
    }

    /** The place on a road that is closest to any point on the map. */
    Spot nearest(Point point) {
        Spot best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Edge edge : edges) {
            Spot spot = new Spot(edge, Geo.metersAlong(edge.from().position(), edge.to().position(), point));
            double distance = Geo.meters(point, spot.position());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = spot;
            }
        }
        return best;
    }

    /** A random drive of at least the given length that ends with this road. */
    List<Edge> routeTo(Edge destination, double minMeters, RandomGenerator random) {
        ArrayDeque<Edge> route = new ArrayDeque<>(List.of(destination));
        Edge backwards = destination.reversed();
        double length = 0;
        while (length < minMeters) {
            backwards = next(backwards, random);
            route.addFirst(backwards.reversed());
            length += backwards.meters();
        }
        return List.copyOf(route);
    }

    double kilometers() {
        return lengthUpTo[lengthUpTo.length - 1] / 2 / 1000; // each road is stored in both directions
    }
}
