package ro.hopa.simulator;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Downloads the streets of Cluj from OpenStreetMap once and keeps them in a file. */
@Component
public class RoadLoader {
    private static final Logger log = LoggerFactory.getLogger(RoadLoader.class);
    private static final Duration RETRY_AFTER = Duration.ofSeconds(30);

    private final Path file;
    private final List<String> servers;
    private final String query;
    private final ObjectMapper json;
    private final RestClient http;
    private volatile List<StreetController.Street> streets = List.of();
    private volatile RoadGraph roads;

    public RoadLoader(@Value("${hopa.roads.file}") String file,
                      @Value("${hopa.roads.servers}") String[] servers,
                      @Value("${hopa.roads.query}") String query,
                      RestClient.Builder builder,
                      ObjectMapper json) {
        this.file = Path.of(file);
        this.servers = List.of(servers);
        this.query = query;
        this.json = json;
        SimpleClientHttpRequestFactory slow = new SimpleClientHttpRequestFactory();
        slow.setConnectTimeout(Duration.ofSeconds(10));
        slow.setReadTimeout(Duration.ofSeconds(120));
        this.http = builder.clone()
                .requestFactory(slow)
                .defaultHeader(HttpHeaders.USER_AGENT, "Hopa/0.1 (student project, UBB Cluj)")
                .build();
    }

    Optional<RoadGraph> roads() {
        return Optional.ofNullable(roads);
    }

    List<StreetController.Street> streets() {
        return streets;
    }

    /** Name of the closest street within 40 m, or an empty text. */
    String streetAt(Geo.Point place) {
        double best = 40;
        String name = "";
        for (StreetController.Street street : streets) {
            if (street.name().isEmpty()) {
                continue;
            }
            for (int i = 1; i < street.points().size(); i++) {
                Geo.Point a = toPoint(street.points().get(i - 1));
                Geo.Point b = toPoint(street.points().get(i));
                double length = Geo.meters(a, b);
                if (length == 0) {
                    continue;
                }
                double distance = Geo.meters(place, Geo.between(a, b, Geo.metersAlong(a, b, place) / length));
                if (distance < best) {
                    best = distance;
                    name = street.name();
                }
            }
        }
        return name;
    }

    private static Geo.Point toPoint(double[] lonLat) {
        return new Geo.Point(lonLat[1], lonLat[0]);
    }

    @PostConstruct
    void loadInBackground() {
        Thread.ofVirtual().name("road-loader").start(this::loadUntilDone);
    }

    private void loadUntilDone() {
        while (roads == null) {
            try {
                roads = Files.exists(file) ? readFile() : download();
                log.info("Streets loaded: {} km", Math.round(roads.kilometers()));
            } catch (IOException | RuntimeException e) {
                log.warn("Could not load the streets, next try in {} s: {}", RETRY_AFTER.toSeconds(), e.toString());
                try {
                    Thread.sleep(RETRY_AFTER);
                } catch (InterruptedException stop) {
                    return;
                }
            }
        }
    }

    private RoadGraph readFile() throws IOException {
        try {
            return use(Files.readAllBytes(file));
        } catch (IOException | RuntimeException broken) {
            Files.delete(file); // download it again on the next try
            throw broken;
        }
    }

    private RoadGraph use(byte[] answer) throws IOException {
        RoadGraph graph = OverpassParser.parse(answer, json);
        streets = OverpassParser.streets(answer, json);
        return graph;
    }

    private RoadGraph download() throws IOException {
        RuntimeException last = new IllegalStateException("No server configured");
        for (String server : servers) {
            try {
                log.info("Downloading the streets of Cluj from {}", server);
                byte[] answer = http.post().uri(server)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body("data=" + URLEncoder.encode(query, StandardCharsets.UTF_8))
                        .retrieve()
                        .body(byte[].class);
                RoadGraph graph = use(answer);
                Files.write(file, answer);
                return graph;
            } catch (RuntimeException e) {
                log.warn("{} did not work: {}", server, e.toString());
                last = e;
            }
        }
        throw last;
    }
}
