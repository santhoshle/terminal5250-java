package dev.santhoshle.term5250.web.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import dev.santhoshle.term5250.web.websocket.TerminalWebSocketHandler;

/**
 * Registers the terminal WebSocket endpoint at {@code /ws/terminal}.
 *
 * <p>The connect-executor used by {@link TerminalWebSocketHandler} is intentionally NOT a
 * {@code @Bean} defined here: this class's constructor depends on the handler, so a
 * factory-method bean declared on this same class that the handler also depends on would form
 * a circular bean dependency. The handler owns its own executor directly instead.</p>
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final TerminalWebSocketHandler terminalWebSocketHandler;
    private final WebAccessProperties access;

    public WebSocketConfig(TerminalWebSocketHandler terminalWebSocketHandler, WebAccessProperties access) {
        this.terminalWebSocketHandler = terminalWebSocketHandler;
        this.access = access;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Without allowed origins Spring accepts only a page served by this same host, which
        // stops another website from driving a logged-in user's terminal.
        var registration = registry.addHandler(terminalWebSocketHandler, "/ws/terminal");
        if (!access.getAllowedOrigins().isEmpty()) {
            registration.setAllowedOriginPatterns(access.getAllowedOrigins().toArray(String[]::new));
        }
    }
}
