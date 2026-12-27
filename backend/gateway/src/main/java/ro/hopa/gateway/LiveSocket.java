package ro.hopa.gateway;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import ro.hopa.contracts.Topics;

/**
 * Pushes live messages to every open map.
 *
 * A browser is connected to one gateway replica, but the message may come from anywhere. Every
 * replica therefore listens to the same Redis channel and forwards to its own browsers.
 */
@Component
public class LiveSocket extends TextWebSocketHandler {
    private static final int SEND_TIMEOUT_MS = 5_000;
    private static final int BUFFER_BYTES = 1024 * 1024;

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.put(session.getId(), new ConcurrentWebSocketSessionDecorator(session, SEND_TIMEOUT_MS, BUFFER_BYTES));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
    }

    void broadcast(String message) {
        TextMessage text = new TextMessage(message);
        for (WebSocketSession session : sessions.values()) {
            try {
                session.sendMessage(text);
            } catch (IOException | RuntimeException e) {
                // Too slow or gone. The browser reconnects by itself.
                sessions.remove(session.getId());
            }
        }
    }

    @Configuration
    @EnableWebSocket
    static class Config {

        @Bean
        WebSocketConfigurer liveSocketRoute(LiveSocket socket) {
            // Read-only public data, so any origin may listen.
            return registry -> registry.addHandler(socket, "/ws").setAllowedOriginPatterns("*");
        }

        @Bean
        RedisMessageListenerContainer liveMessages(RedisConnectionFactory redis, LiveSocket socket) {
            RedisMessageListenerContainer container = new RedisMessageListenerContainer();
            container.setConnectionFactory(redis);
            container.addMessageListener(
                    (message, pattern) -> socket.broadcast(new String(message.getBody(), StandardCharsets.UTF_8)),
                    new ChannelTopic(Topics.LIVE_CHANNEL));
            return container;
        }
    }
}
