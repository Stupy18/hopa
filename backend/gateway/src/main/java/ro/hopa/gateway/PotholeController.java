package ro.hopa.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class PotholeController {
    private final InternalServices services;

    public PotholeController(InternalServices services) {
        this.services = services;
    }

    @Operation(summary = "Name of the street at a place", description = "Empty when no named street is within 40 m.")
    @GetMapping("/api/v1/streets/name")
    public JsonNode streetName(@RequestParam("lat") double lat, @RequestParam("lon") double lon) {
        return services.simulator().get()
                .uri("/internal/streets/name?lat={lat}&lon={lon}", lat, lon)
                .retrieve()
                .body(JsonNode.class);
    }

    @Operation(summary = "Potholes inside a map window",
            description = "bbox = minLon,minLat,maxLon,maxLat. The default covers Cluj-Napoca and its surroundings.")
    @GetMapping("/api/v1/potholes")
    public JsonNode find(@RequestParam(name = "bbox", defaultValue = "23.3,46.6,23.9,46.95") double[] bbox) {
        if (bbox.length != 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bbox needs 4 numbers: minLon,minLat,maxLon,maxLat");
        }
        return services.roadmap().get()
                .uri("/internal/potholes?minLon={a}&minLat={b}&maxLon={c}&maxLat={d}", bbox[0], bbox[1], bbox[2], bbox[3])
                .retrieve()
                .body(JsonNode.class);
    }
}
