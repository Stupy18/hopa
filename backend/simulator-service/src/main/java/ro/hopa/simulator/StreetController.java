package ro.hopa.simulator;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Street lines and names for the PDF reports. Only reachable inside the Docker network. */
@RestController
public class StreetController {
    private final RoadLoader loader;

    public StreetController(RoadLoader loader) {
        this.loader = loader;
    }

    /** Points are [lon, lat]. */
    public record Street(String name, List<double[]> points) {
        boolean touches(double minLon, double minLat, double maxLon, double maxLat) {
            return points.stream().anyMatch(p -> p[0] >= minLon && p[0] <= maxLon && p[1] >= minLat && p[1] <= maxLat);
        }
    }

    public record StreetName(String name) {
    }

    @GetMapping("/internal/streets/name")
    public StreetName name(@RequestParam("lat") double lat, @RequestParam("lon") double lon) {
        if (loader.roads().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The streets are still being downloaded");
        }
        return new StreetName(loader.streetAt(new Geo.Point(lat, lon)));
    }

    @GetMapping("/internal/streets")
    public List<Street> streets(@RequestParam("minLon") double minLon,
                                @RequestParam("minLat") double minLat,
                                @RequestParam("maxLon") double maxLon,
                                @RequestParam("maxLat") double maxLat) {
        if (loader.roads().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The streets are still being downloaded");
        }
        return loader.streets().stream().filter(s -> s.touches(minLon, minLat, maxLon, maxLat)).toList();
    }
}
