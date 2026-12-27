package ro.hopa.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The default passwords and the default signing key are public on GitHub. With them, Hopa answers only on
 * this computer, so nobody can open it to the internet by accident.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class DefaultSecretsGuard extends OncePerRequestFilter {
    /** "web" is nginx, as the simulator calls it inside the Docker network. */
    private static final Set<String> LOCAL_NAMES = Set.of("localhost", "127.0.0.1", "[::1]", "::1", "web");

    private final boolean defaultsInUse;

    public DefaultSecretsGuard(GatewayProperties properties) {
        this.defaultsInUse = properties.jwtSecret().startsWith("local-development")
                || properties.jwtSecret().startsWith("write-a-long")
                || properties.users().stream().anyMatch(DefaultSecretsGuard::hasDefaultPassword);
    }

    private static boolean hasDefaultPassword(GatewayProperties.User user) {
        return user.password().equals(user.username()) || user.password().equals("change-me");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (defaultsInUse && !LOCAL_NAMES.contains(request.getServerName())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/problem+json");
            response.getWriter().write("{\"status\":403,\"detail\":\"Hopa still uses its default passwords. "
                    + "Set your own in the .env file before using it from other devices (see README).\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
