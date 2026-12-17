package dev.santhoshle.term5250.core.config;

/**
 * Immutable connection parameters for a single terminal session.
 */
public record SessionConfig(
    String host,
    int port,
    boolean useTls,
    String deviceName,
    CodePage codePage,
    int rows,
    int cols,
    int connectTimeoutMs,
    int readTimeoutMs
) {
    public static SessionConfig defaults(String host) {
        return new SessionConfig(host, 23, false, "", CodePage.EBCDIC_037,
            24, 80, 10_000, 0);
    }
}
