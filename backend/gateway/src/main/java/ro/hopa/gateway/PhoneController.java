package ro.hopa.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Guests with a phone. They need no account: an admin shows them a QR code with a token that expires soon
 * and is good for nothing but these two requests.
 */
@RestController
@SecurityRequirement(name = "bearer")
public class PhoneController {
    static final String ROLE = "PHONE";
    private static final Duration INVITE_LIFETIME = Duration.ofHours(2);

    private final InternalServices services;
    private final Tokens tokens;

    public PhoneController(InternalServices services, Tokens tokens) {
        this.services = services;
        this.tokens = tokens;
    }

    public record RideRequest(@NotNull UUID phone) {
    }

    /** Severity is what the motion sensor measured, in g. */
    public record ShakeRequest(@NotNull UUID phone, @NotNull @DecimalMin("0") @DecimalMax("20") Double severity) {
    }

    @Operation(summary = "Create an invitation for phones", description = "Valid for 2 hours, for any number of phones.")
    @PostMapping("/api/v1/admin/phone-invites")
    public Tokens.Token invite() {
        return tokens.create("guest", ROLE, INVITE_LIFETIME);
    }

    @Operation(summary = "Ride along in a simulated car",
            description = "Repeat every few seconds. A phone that is silent for 15 seconds has left the car.")
    @PostMapping("/api/v1/phone/rides")
    public JsonNode ride(@Valid @RequestBody RideRequest request) {
        return forward("/internal/simulator/rides", request);
    }

    @Operation(summary = "The phone was shaken", description = "The car hits a pothole where it is now. Other cars follow.")
    @PostMapping("/api/v1/phone/shakes")
    public JsonNode shake(@Valid @RequestBody ShakeRequest request) {
        return forward("/internal/simulator/shakes", request);
    }

    private JsonNode forward(String path, Object body) {
        return services.simulator().post().uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);
    }
}
