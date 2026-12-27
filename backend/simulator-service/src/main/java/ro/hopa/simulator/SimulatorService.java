package ro.hopa.simulator;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import ro.hopa.contracts.Topics;
import ro.hopa.simulator.RoadGraph.Spot;
import ro.hopa.simulator.SimulatorController.Mode;
import ro.hopa.simulator.SimulatorController.PlaceRequest;
import ro.hopa.simulator.SimulatorController.Placed;
import ro.hopa.simulator.SimulatorController.RepairRequest;
import ro.hopa.simulator.SimulatorController.Repaired;
import ro.hopa.simulator.SimulatorController.Ride;
import ro.hopa.simulator.SimulatorController.Shake;
import ro.hopa.simulator.SimulatorController.ShakeRequest;
import ro.hopa.simulator.SimulatorController.StartRequest;
import ro.hopa.simulator.SimulatorController.Status;

@Service
public class SimulatorService {
    private static final Logger log = LoggerFactory.getLogger(SimulatorService.class);
    private static final long TICK_MS = 250;
    private static final double FOUND_WITHIN_METERS = 15;
    private static final double MAX_METERS_TO_STREET = 100;

    private final RoadLoader roadLoader;
    private final GatewayClient gateway;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Random random = new Random();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();

    /** One run, from start to stop. Only the clock thread changes it. */
    private static final class Run {
        private final StartRequest request;
        private final RoadGraph roads;
        private final Simulation simulation;
        private long lastTick = System.nanoTime();
        private double potholesDue;
        private volatile long bumpsSent;
        private ScheduledFuture<?> timer;

        private Run(StartRequest request, RoadGraph roads, Simulation simulation) {
            this.request = request;
            this.roads = roads;
            this.simulation = simulation;
        }
    }

    /** Potholes placed by hand. They stay until the map is cleared, also after a stop. */
    private final List<PlaceRequest> placed = new CopyOnWriteArrayList<>();
    private Run current;
    private boolean running;
    /** Only used on the clock thread. */
    private boolean ridersShown;

    public SimulatorService(RoadLoader roadLoader, GatewayClient gateway, StringRedisTemplate redis, ObjectMapper json) {
        this.roadLoader = roadLoader;
        this.gateway = gateway;
        this.redis = redis;
        this.json = json;
    }

    public synchronized void start(StartRequest request) {
        RoadGraph roads = streets();
        stop();
        gateway.login();
        boolean traffic = request.mode() == Mode.TRAFFIC;
        Run run = new Run(request, roads,
                new Simulation(roads, traffic ? request.cars() : 0, traffic ? request.hiddenPotholes() : 0, random));
        if (traffic) {
            for (PlaceRequest p : placed) {
                run.simulation.place(roads.nearest(new Geo.Point(p.lat(), p.lon())), p.severity());
            }
        }
        run.timer = clock.scheduleWithFixedDelay(() -> tick(run), 0, TICK_MS, TimeUnit.MILLISECONDS);
        current = run;
        running = true;
    }

    public synchronized void stop() {
        if (running) {
            running = false;
            current.timer.cancel(false);
            // On the clock thread, so it comes after the last tick.
            clock.execute(() -> {
                publishCars(List.of());
                publishRiders(List.of());
            });
        }
    }

    /** Stops, and forgets the last run and the potholes placed by hand. */
    public synchronized void reset() {
        stop();
        placed.clear();
        current = null;
    }

    /** Puts a real pothole on the closest street. The rest of the system has to discover it. */
    public synchronized Placed place(PlaceRequest request) {
        Geo.Point wanted = new Geo.Point(request.lat(), request.lon());
        Spot spot = streets().nearest(wanted);
        Geo.Point where = spot.position();
        if (Geo.meters(wanted, where) > MAX_METERS_TO_STREET) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "There is no street in Cluj within 100 m of this point.");
        }
        int carsSent = 0;
        if (running && current.request.mode() == Mode.TRAFFIC) {
            Run run = current;
            carsSent = onClockThread(() -> run.simulation.place(spot, request.severity()));
        }
        placed.add(new PlaceRequest(where.lat(), where.lon(), request.severity()));
        return new Placed(where.lat(), where.lon(), request.severity(), carsSent);
    }

    /** Fixes the closest street. The rest of the system has to notice it by itself. */
    public synchronized Repaired repair(RepairRequest request) {
        if (!running || current.request.mode() != Mode.TRAFFIC) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Start Traffic first. Without cars, nobody can notice the repair.");
        }
        Run run = current;
        Spot spot = streets().nearest(new Geo.Point(request.lat(), request.lon()));
        int carsSent = onClockThread(() -> run.simulation.repair(spot));
        placed.removeIf(p -> Geo.meters(new Geo.Point(p.lat(), p.lon()), spot.position()) <= 30);
        return new Repaired(carsSent);
    }

    /** Called every few seconds by each phone. */
    public Ride ride(UUID phone) {
        Run run = trafficOrRefuse();
        Simulation.RiderPosition rider = onClockThread(() -> run.simulation.ride(phone, System.currentTimeMillis()));
        if (rider == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "All cars are taken. Try again in a moment.");
        }
        return new Ride(rider.name(), roadLoader.streetAt(rider.position()));
    }

    public Shake shake(ShakeRequest request) {
        Run run = trafficOrRefuse();
        Geo.Point where = onClockThread(
                () -> run.simulation.shake(request.phone(), request.severity(), System.currentTimeMillis()));
        if (where == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Too fast. Wait a second and shake again.");
        }
        return new Shake(roadLoader.streetAt(where));
    }

    private synchronized Run trafficOrRefuse() {
        if (!running || current.request.mode() != Mode.TRAFFIC) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Waiting for traffic to start on the big screen.");
        }
        return current;
    }

    /** The cars belong to the clock thread, so changes to them wait for their turn there. */
    private <T> T onClockThread(Callable<T> change) {
        try {
            return clock.submit(change).get();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private RoadGraph streets() {
        return roadLoader.roads().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "The streets of Cluj are still being downloaded. Try again in a minute."));
    }

    public Status status() {
        Run run;
        boolean isRunning;
        synchronized (this) {
            run = current;
            isRunning = running;
        }
        boolean roadsReady = roadLoader.roads().isPresent();
        if (run == null) {
            return new Status(roadsReady, false, null, 0, 0, 0, 0, 0, placed);
        }
        if (run.request.mode() == Mode.RANDOM) {
            return new Status(roadsReady, isRunning, Mode.RANDOM, 0, 0, 0, 0, run.bumpsSent, placed);
        }
        List<Geo.Point> detected = gateway.potholes();
        int hidden = run.simulation.hiddenCount();
        int found = run.simulation.countFound(detected, FOUND_WITHIN_METERS);
        int wrong = run.simulation.countWrong(detected);
        return new Status(roadsReady, isRunning, run.request.mode(), run.request.cars(), hidden, found, wrong, run.bumpsSent, placed);
    }

    private void tick(Run run) {
        // An exception here would end the timer silently, so everything is caught.
        try {
            long now = System.nanoTime();
            double seconds = Math.min((now - run.lastTick) / 1e9, 1);
            run.lastTick = now;

            List<Simulation.Drive> drives;
            if (run.request.mode() == Mode.TRAFFIC) {
                Simulation.Step step = run.simulation.advance(seconds * run.request.speed());
                drives = step.drives();
                publishCars(run.simulation.carPositions());
                publishHits(step.hits());
                publishRiders(run.simulation.riderPositions());
            } else {
                drives = new ArrayList<>();
                run.potholesDue += seconds * run.request.potholesPerSecond();
                for (; run.potholesDue >= 1; run.potholesDue--) {
                    drives.addAll(Simulation.randomPothole(run.roads, random));
                }
            }
            if (!drives.isEmpty()) {
                gateway.send(drives);
                run.bumpsSent += drives.stream().mapToInt(d -> d.bumps().size()).sum();
            }
        } catch (RestClientException e) {
            log.warn("The gateway did not accept the drives: {}", e.getMessage());
        } catch (RuntimeException e) {
            log.error("Simulator tick failed", e);
        }
    }

    private void publishCars(List<Geo.Point> cars) {
        publish("cars", cars);
    }

    private void publishHits(List<Geo.Point> hits) {
        if (!hits.isEmpty()) {
            publish("hits", hits);
        }
    }

    private void publishRiders(List<Simulation.RiderPosition> riders) {
        if (riders.isEmpty() && !ridersShown) {
            return;
        }
        ridersShown = !riders.isEmpty();
        publishLive("riders", riders.stream()
                .map(r -> Map.of("name", r.name(), "lon", round(r.position().lon()), "lat", round(r.position().lat())))
                .toList());
    }

    private void publish(String type, List<Geo.Point> points) {
        List<double[]> positions = points.stream()
                .map(p -> new double[] {round(p.lon()), round(p.lat())})
                .toList();
        publishLive(type, positions);
    }

    /** Cars, hits and phones are only for show, so they skip Kafka and go straight to the browsers. */
    private void publishLive(String type, List<?> data) {
        try {
            redis.convertAndSend(Topics.LIVE_CHANNEL,
                    json.writeValueAsString(Map.of("type", type, "data", data)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double round(double degrees) {
        return Math.round(degrees * 1e5) / 1e5;
    }

    @PreDestroy
    void shutdown() {
        clock.shutdownNow();
    }
}
