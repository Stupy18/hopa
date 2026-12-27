package ro.hopa.roadmap;

import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ro.hopa.contracts.PotholeEvent;
import ro.hopa.contracts.Topics;

/** Only reachable inside the Docker network; the gateway is the public door. */
@RestController
public class PotholeController {
    private static final int MAX_RESULTS = 5000;

    private final PotholeRepository potholes;
    private final StringRedisTemplate redis;

    public PotholeController(PotholeRepository potholes, StringRedisTemplate redis) {
        this.potholes = potholes;
        this.redis = redis;
    }

    @GetMapping("/internal/potholes")
    public List<PotholeEvent> find(@RequestParam("minLon") double minLon,
                                   @RequestParam("minLat") double minLat,
                                   @RequestParam("maxLon") double maxLon,
                                   @RequestParam("maxLat") double maxLat) {
        return potholes.findIn(minLon, minLat, maxLon, maxLat, MAX_RESULTS);
    }

    @DeleteMapping("/internal/data")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAll() {
        potholes.deleteAll();
        redis.convertAndSend(Topics.LIVE_CHANNEL, "{\"type\":\"reset\"}");
    }
}
