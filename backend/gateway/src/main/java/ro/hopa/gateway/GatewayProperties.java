package ro.hopa.gateway;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("hopa")
public record GatewayProperties(
        String jwtSecret,
        List<User> users,
        String detectionUrl,
        String roadmapUrl,
        String simulatorUrl,
        String reportUrl) {

    /** Fixed users for now; a real accounts service can replace this list later. */
    public record User(String username, String password, String role) {
    }
}
