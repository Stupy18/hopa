package ro.hopa.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ro.hopa.contracts.ReportJob;

/** Reports take a while, so a request only puts a job into RabbitMQ. The result is announced live. */
@RestController
@RequestMapping("/api/v1/reports")
@SecurityRequirement(name = "bearer")
public class ReportController {
    private static final double MAX_DEGREES = 1;
    private static final long CONFIRM_TIMEOUT_MS = 5_000;

    private final RabbitTemplate rabbit;
    private final InternalServices services;
    private final ObjectMapper json;

    public ReportController(RabbitTemplate rabbit, InternalServices services, ObjectMapper json) {
        this.rabbit = rabbit;
        this.services = services;
        this.json = json;
    }

    public record ReportRequest(
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double minLon,
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double minLat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double maxLon,
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double maxLat) {
    }

    public record ReportAccepted(UUID id, String status, Instant requestedAt) {
    }

    @Operation(summary = "Ask for a PDF report about a part of the map")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ReportAccepted create(@Valid @RequestBody ReportRequest area, Authentication user) {
        double width = area.maxLon() - area.minLon();
        double height = area.maxLat() - area.minLat();
        if (width <= 0 || height <= 0 || width > MAX_DEGREES || height > MAX_DEGREES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The area is empty or too large. Zoom in and try again.");
        }
        ReportJob job = new ReportJob(UUID.randomUUID(), user.getName(),
                area.minLon(), area.minLat(), area.maxLon(), area.maxLat(), Instant.now());
        send(job);
        return new ReportAccepted(job.id(), "QUEUED", job.requestedAt());
    }

    /** Returns only after RabbitMQ has confirmed that it has the job. */
    private void send(ReportJob job) {
        try {
            String message = json.writeValueAsString(job);
            rabbit.invoke(channel -> {
                channel.convertAndSend(ReportJob.QUEUE, message);
                channel.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
                return null;
            });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        } catch (AmqpException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "RabbitMQ did not accept the report job", e);
        }
    }

    @Operation(summary = "Your last 5 reports")
    @GetMapping
    public JsonNode latest(Authentication user) {
        return services.reports().get().uri("/internal/reports?user={user}", user.getName())
                .retrieve()
                .body(JsonNode.class);
    }

    @Operation(summary = "Download a finished report")
    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable("id") UUID id, Authentication user) {
        byte[] pdf = services.reports().get().uri("/internal/reports/{id}/pdf?user={user}", id, user.getName())
                .retrieve()
                .body(byte[].class);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"hopa-report.pdf\"")
                .body(pdf);
    }

    @Configuration
    static class QueueConfig {
        /** Same settings as in the report service, so either service may start first. */
        @Bean
        Queue reportJobs() {
            return QueueBuilder.durable(ReportJob.QUEUE)
                    .deadLetterExchange("")
                    .deadLetterRoutingKey(ReportJob.FAILED_QUEUE)
                    .build();
        }
    }
}
