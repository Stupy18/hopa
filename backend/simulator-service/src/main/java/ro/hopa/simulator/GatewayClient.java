package ro.hopa.simulator;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import ro.hopa.contracts.PotholeEvent;

/** The simulator uses the public API through the load balancer, exactly like a phone would. */
@Component
public class GatewayClient {
    private static final int MAX_BATCH = 200;

    private final RestClient http;
    private final String username;
    private final String password;
    private volatile String token;

    public GatewayClient(@Value("${hopa.api-url}") String url,
                         @Value("${hopa.username}") String username,
                         @Value("${hopa.password}") String password,
                         RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.http = builder.clone().requestFactory(factory).baseUrl(url).build();
        this.username = username;
        this.password = password;
    }

    void login() {
        JsonNode response = http.post().uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", username, "password", password))
                .retrieve()
                .body(JsonNode.class);
        token = response.path("token").asText();
    }

    void send(List<Simulation.Drive> drives) {
        for (int from = 0; from < drives.size(); from += MAX_BATCH) {
            List<Simulation.Drive> batch = drives.subList(from, Math.min(from + MAX_BATCH, drives.size()));
            http.post().uri("/api/v1/drives")
                    .headers(h -> h.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("drives", batch))
                    .retrieve()
                    .toBodilessEntity();
        }
    }

    List<Geo.Point> potholes() {
        PotholeEvent[] potholes = http.get().uri("/api/v1/potholes").retrieve().body(PotholeEvent[].class);
        return Arrays.stream(potholes)
                .filter(p -> p.status() == PotholeEvent.Status.ACTIVE)
                .map(p -> new Geo.Point(p.lat(), p.lon()))
                .toList();
    }
}
