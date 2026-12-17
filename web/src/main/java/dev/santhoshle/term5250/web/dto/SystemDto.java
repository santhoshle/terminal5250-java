package dev.santhoshle.term5250.web.dto;

/**
 * Public system listing shape. {@code host}/{@code port} are only included when explicitly
 * requested via {@code GET /api/systems/{id}} — they are not credentials, just informational,
 * but the list endpoint omits them to keep the default listing minimal.
 */
public record SystemDto(String id, String displayName, String host, Integer port) {

    public static SystemDto summary(String id, String displayName) {
        return new SystemDto(id, displayName, null, null);
    }

    public static SystemDto detail(String id, String displayName, String host, int port) {
        return new SystemDto(id, displayName, host, port);
    }
}
