package ro.hopa.gateway;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(12);

    private final GatewayProperties properties;
    private final Tokens tokens;

    public AuthController(GatewayProperties properties, Tokens tokens) {
        this.properties = properties;
        this.tokens = tokens;
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {
    }

    @PostMapping("/login")
    public Tokens.Token login(@Valid @RequestBody LoginRequest request) {
        GatewayProperties.User user = properties.users().stream()
                .filter(u -> u.username().equals(request.username()))
                .filter(u -> sameText(u.password(), request.password()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong username or password"));

        return tokens.create(user.username(), user.role(), TOKEN_LIFETIME);
    }

    /** Takes the same time whether the first or the last character is wrong. */
    private static boolean sameText(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
