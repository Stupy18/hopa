package ro.hopa.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ro.hopa.contracts.DriveEvent;
import ro.hopa.contracts.GeoCell;
import ro.hopa.contracts.Topics;

/** Accepts what cars have felt and hands it to Kafka. 202 means "stored in Kafka", not "is a pothole". */
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearer")
public class DriveController {
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final Pseudonyms pseudonyms;

    public DriveController(KafkaTemplate<String, String> kafka, ObjectMapper json, Pseudonyms pseudonyms) {
        this.kafka = kafka;
        this.json = json;
        this.pseudonyms = pseudonyms;
    }

    public record PointRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon) {
    }

    /** The reporter is only used for admins and the simulator. Drivers get a name that changes every day. */
    public record BumpRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon,
            @NotNull @DecimalMin("0") @DecimalMax("20") Double severity,
            @DecimalMin("0") @DecimalMax("300") Double speedKmh,
            @Size(max = 64) String reporter) {
    }

    public record DriveRequest(
            @Size(max = 64) String reporter,
            @NotEmpty @Size(max = 500) List<@Valid @NotNull PointRequest> points,
            @NotNull @Size(max = 100) List<@Valid @NotNull BumpRequest> bumps) {
    }

    public record BatchRequest(@NotEmpty @Size(max = 200) List<@Valid @NotNull DriveRequest> drives) {
    }

    public record Accepted(int accepted) {
    }

    @Operation(summary = "Report one bump",
            description = "Three different reporters at the same spot make a pothole. "
                    + "As admin, send this three times with reporter car-1, car-2 and car-3.")
    @PostMapping("/bumps")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Accepted reportBump(@Valid @RequestBody BumpRequest bump, Authentication user) {
        PointRequest place = new PointRequest(bump.lat(), bump.lon());
        return publish(List.of(new DriveRequest(bump.reporter(), List.of(place), List.of(bump))), user);
    }

    @Operation(summary = "Report up to 200 pieces of road",
            description = "Each one is a path of a few hundred meters with the bumps felt on it. "
                    + "A path without bumps is useful too: it shows that the road is fine or has been repaired.")
    @PostMapping("/drives")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Accepted reportDrives(@Valid @RequestBody BatchRequest batch, Authentication user) {
        return publish(batch.drives(), user);
    }

    private Accepted publish(List<DriveRequest> drives, Authentication user) {
        boolean mayNameReporter = user.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SIMULATOR"));
        List<CompletableFuture<?>> sends = new ArrayList<>();
        for (DriveRequest drive : drives) {
            boolean named = mayNameReporter && drive.reporter() != null && !drive.reporter().isBlank();
            DriveEvent event = new DriveEvent(
                    UUID.randomUUID(),
                    named ? drive.reporter().strip() : pseudonyms.today(user.getName()),
                    drive.points().stream().map(p -> new DriveEvent.Point(p.lat(), p.lon())).toList(),
                    drive.bumps().stream().map(DriveController::toBump).toList(),
                    Instant.now());
            DriveEvent.Point start = event.points().getFirst();
            sends.add(kafka.send(Topics.DRIVES, GeoCell.of(start.lat(), start.lon()), toJson(event)));
        }
        waitFor(sends);
        return new Accepted(drives.size());
    }

    private static DriveEvent.Bump toBump(BumpRequest bump) {
        return new DriveEvent.Bump(bump.lat(), bump.lon(), bump.severity(), bump.speedKmh() == null ? 0 : bump.speedKmh());
    }

    private String toJson(DriveEvent event) {
        try {
            return json.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void waitFor(List<CompletableFuture<?>> sends) {
        try {
            CompletableFuture.allOf(sends.toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kafka did not accept the report", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted", e);
        }
    }

    @Configuration
    static class TopicConfig {
        @Bean
        NewTopic drivesTopic() {
            return TopicBuilder.name(Topics.DRIVES).partitions(3).replicas(1).build();
        }
    }
}
