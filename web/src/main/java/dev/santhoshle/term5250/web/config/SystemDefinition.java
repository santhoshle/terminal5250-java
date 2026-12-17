package dev.santhoshle.term5250.web.config;

import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.config.SessionConfig;

/**
 * One predefined AS/400 system a browser session may connect to, sourced entirely from
 * {@code application.properties} (never from client input).
 */
public record SystemDefinition(String id, String displayName, String host, int port,
                                boolean useTls, CodePage codePage) {

    public SessionConfig toSessionConfig() {
        return new SessionConfig(host, port, useTls, "", codePage, 24, 80, 10_000, 0);
    }
}
