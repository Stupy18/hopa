package ro.hopa.simulator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import ro.hopa.simulator.RoadGraph.Node;
import ro.hopa.simulator.StreetController.Street;

/** Turns an OpenStreetMap (Overpass API, "out geom") answer into a street network. */
final class OverpassParser {

    private OverpassParser() {
    }

    static RoadGraph parse(byte[] answer, ObjectMapper json) throws IOException {
        List<List<Node>> streets = new ArrayList<>();
        for (JsonNode way : json.readTree(answer).path("elements")) {
            JsonNode ids = way.path("nodes");
            JsonNode points = way.path("geometry");
            if (ids.isEmpty() || ids.size() != points.size()) {
                continue;
            }
            List<Node> street = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) {
                JsonNode point = points.get(i);
                street.add(new Node(ids.get(i).asLong(),
                        new Geo.Point(point.path("lat").asDouble(), point.path("lon").asDouble())));
            }
            streets.add(street);
        }
        return RoadGraph.of(streets);
    }

    /** The same streets as lines with names, for drawing. */
    static List<Street> streets(byte[] answer, ObjectMapper json) throws IOException {
        List<Street> streets = new ArrayList<>();
        for (JsonNode way : json.readTree(answer).path("elements")) {
            List<double[]> points = new ArrayList<>();
            for (JsonNode point : way.path("geometry")) {
                points.add(new double[] {point.path("lon").asDouble(), point.path("lat").asDouble()});
            }
            streets.add(new Street(way.path("tags").path("name").asText(""), points));
        }
        return streets;
    }
}
