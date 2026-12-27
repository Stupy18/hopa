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
import ro.hopa.contracts.BumpEvent;
import ro.hopa.contracts.GeoCell;
import ro.hopa.contracts.Topics;

/** Accepts bumps and hands them to Kafka. 202 means "stored in Kafka", not "is a pothole". */
@RestController
@RequestMapping("/api/v1/bumps")
@SecurityRequirement(name = "bearer")
public class BumpController {
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;

    public BumpController(KafkaTemplate<String, String> kafka, ObjectMapper json) {
        this.kafka = kafka;
        this.json = json;
    }

    /** The reporter is only used for admins and the simulator; for drivers it is always the login name. */
    public record BumpRequest(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon,
            @NotNull @DecimalMin("0") @DecimalMax("20") Double severity,
            @DecimalMin("0") @DecimalMax("300") Double speedKmh,
            @Size(max = 64) String reporter) {
    }

    public record BatchRequest(@NotEmpty @Size(max = 500) List<@Valid @NotNull BumpRequest> bumps) {
    }

    public record Accepted(int accepted) {
    }

    @Operation(summary = "Report one bump",
            description = "Three different reporters at the same spot make a pothole. "
                    + "As admin, send this three times with reporter car-1, car-2 and car-3.")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Accepted report(@Valid @RequestBody BumpRequest bump, Authentication user) {
        return publish(List.of(bump), user);
    }

    @Operation(summary = "Report up to 500 bumps at once")
    @PostMapping("/batch")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Accepted reportBatch(@Valid @RequestBody BatchRequest batch, Authentication user) {
        return publish(batch.bumps(), user);
    }

    private Accepted publish(List<BumpRequest> bumps, Authentication user) {
        boolean mayNameReporter = user.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SIMULATOR"));
        List<CompletableFuture<?>> sends = new ArrayList<>();
        for (BumpRequest bump : bumps) {
            boolean named = mayNameReporter && bump.reporter() != null && !bump.reporter().isBlank();
            BumpEvent event = new BumpEvent(
                    UUID.randomUUID(),
                    named ? bump.reporter() : user.getName(),
                    bump.lat(),
                    bump.lon(),
                    bump.severity(),
                    bump.speedKmh() == null ? 0 : bump.speedKmh(),
                    Instant.now());
            sends.add(kafka.send(Topics.BUMPS, GeoCell.of(event.lat(), event.lon()), toJson(event)));
        }
        waitFor(sends);
        return new Accepted(bumps.size());
    }

    private String toJson(BumpEvent event) {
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
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kafka did not accept the bumps", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted", e);
        }
    }

    @Configuration
    static class TopicConfig {
        @Bean
        NewTopic bumpsTopic() {
            return TopicBuilder.name(Topics.BUMPS).partitions(3).replicas(1).build();
        }
    }
}
