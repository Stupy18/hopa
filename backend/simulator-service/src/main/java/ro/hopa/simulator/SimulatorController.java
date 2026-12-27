package ro.hopa.simulator;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only reachable inside the Docker network; the gateway checks that the user is an admin. */
@RestController
@RequestMapping("/internal/simulator")
public class SimulatorController {
    private final SimulatorService simulator;

    public SimulatorController(SimulatorService simulator) {
        this.simulator = simulator;
    }

    public enum Mode { TRAFFIC, RANDOM }

    public record StartRequest(Mode mode, int cars, int speed, int hiddenPotholes, int potholesPerSecond) {
    }

    public record PlaceRequest(double lat, double lon, double severity) {
    }

    public record RideRequest(UUID phone) {
    }

    public record ShakeRequest(UUID phone, double severity) {
    }

    /** Name on the big map, and the street the car is on now. */
    public record Ride(String name, String street) {
    }

    public record Shake(String street) {
    }

    public record RepairRequest(double lat, double lon) {
    }

    public record Repaired(int carsSent) {
    }

    /** Where the pothole ended up (on the closest street) and how many cars are on their way to it. */
    public record Placed(double lat, double lon, double severity, int carsSent) {
    }

    /** hidden, found and wrong are 0 in RANDOM mode. */
    public record Status(boolean roadsReady, boolean running, Mode mode, int cars, int hidden, int found, int wrong, long bumpsSent,
                         List<PlaceRequest> placed) {
    }

    @GetMapping
    public Status status() {
        return simulator.status();
    }

    @PostMapping("/start")
    public Status start(@RequestBody StartRequest request) {
        simulator.start(request);
        return simulator.status();
    }

    @PostMapping("/stop")
    public Status stop() {
        simulator.stop();
        return simulator.status();
    }

    @PostMapping("/potholes")
    public Placed place(@RequestBody PlaceRequest request) {
        return simulator.place(request);
    }

    @PostMapping("/repairs")
    public Repaired repair(@RequestBody RepairRequest request) {
        return simulator.repair(request);
    }

    @PostMapping("/rides")
    public Ride ride(@RequestBody RideRequest request) {
        return simulator.ride(request.phone());
    }

    @PostMapping("/shakes")
    public Shake shake(@RequestBody ShakeRequest request) {
        return simulator.shake(request);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset() {
        simulator.reset();
    }
}
