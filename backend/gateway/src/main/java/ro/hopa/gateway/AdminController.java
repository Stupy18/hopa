package ro.hopa.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Demo controls: start and stop the simulator, clear the map. */
@RestController
@RequestMapping("/api/v1/admin")
@SecurityRequirement(name = "bearer")
public class AdminController {
    private final InternalServices services;

    public AdminController(InternalServices services) {
        this.services = services;
    }

    public enum Mode { TRAFFIC, RANDOM }

    public record StartRequest(
            @NotNull Mode mode,
            @Min(10) @Max(2000) Integer cars,
            @Min(1) @Max(30) Integer speed,
            @Min(0) @Max(200) Integer hiddenPotholes,
            @Min(1) @Max(20) Integer potholesPerSecond) {

        /** Everything except the mode is optional. */
        public StartRequest {
            cars = cars == null ? 300 : cars;
            speed = speed == null ? 15 : speed;
            hiddenPotholes = hiddenPotholes == null ? 60 : hiddenPotholes;
            potholesPerSecond = potholesPerSecond == null ? 2 : potholesPerSecond;
        }
    }

    public record PlaceRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon,
            @DecimalMin("1.5") @DecimalMax("8") Double severity) {

        public PlaceRequest {
            severity = severity == null ? 4.0 : severity;
        }
    }

    @GetMapping("/simulator")
    public JsonNode status() {
        return services.simulator().get().uri("/internal/simulator").retrieve().body(JsonNode.class);
    }

    @Operation(summary = "Start the simulator",
            description = "TRAFFIC: cars drive on the streets of Cluj and hit hidden potholes. "
                    + "RANDOM: new potholes appear at random places on the streets.")
    @PostMapping("/simulator/start")
    public JsonNode start(@Valid @RequestBody StartRequest request) {
        return services.simulator().post().uri("/internal/simulator/start")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);
    }

    @PostMapping("/simulator/stop")
    public JsonNode stop() {
        return services.simulator().post().uri("/internal/simulator/stop").retrieve().body(JsonNode.class);
    }

    @Operation(summary = "Put a real pothole on the closest street",
            description = "In TRAFFIC mode, six cars are sent over it. The system does not know about it: "
                    + "it appears on the map only after three different cars have felt it. "
                    + "Without traffic, it waits for the next TRAFFIC start.")
    @PostMapping("/simulator/potholes")
    public JsonNode place(@Valid @RequestBody PlaceRequest request) {
        return services.simulator().post().uri("/internal/simulator/potholes")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);
    }

    public record RepairRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon) {
    }

    @Operation(summary = "Repair the road at a pothole",
            description = "Only in TRAFFIC mode. Some cars are sent over it. The system is not told: it notices "
                    + "the repair by itself when no car feels the pothole any more.")
    @PostMapping("/simulator/repairs")
    public JsonNode repair(@Valid @RequestBody RepairRequest request) {
        return services.simulator().post().uri("/internal/simulator/repairs")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);
    }

    @Operation(summary = "Stop the simulator and delete all bumps and potholes")
    @DeleteMapping("/data")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAll() {
        services.simulator().delete().uri("/internal/simulator").retrieve().toBodilessEntity();
        services.detection().delete().uri("/internal/data").retrieve().toBodilessEntity();
        services.roadmap().delete().uri("/internal/data").retrieve().toBodilessEntity();
    }
}
