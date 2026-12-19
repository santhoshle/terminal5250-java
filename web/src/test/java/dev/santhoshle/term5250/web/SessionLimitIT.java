package dev.santhoshle.term5250.web;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import dev.santhoshle.term5250.core.MockAs400Server;

/** With {@code tn5250.web.max-sessions=1} a second browser cannot open a terminal session. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "tn5250.web.max-sessions=1")
@Tag("integration")
class SessionLimitIT {

    private static final MockAs400Server MOCK_SERVER = startMockServer();

    @LocalServerPort
    private int port;

    private static MockAs400Server startMockServer() {
        try {
            return new MockAs400Server();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void registerMockSystem(DynamicPropertyRegistry registry) {
        registry.add("tn5250.systems", () -> "mock");
        registry.add("tn5250.system.mock.name", () -> "Mock AS/400");
        registry.add("tn5250.system.mock.host", () -> "127.0.0.1");
        registry.add("tn5250.system.mock.port", MOCK_SERVER::getPort);
        registry.add("tn5250.system.mock.codepage", () -> "EBCDIC_037");
        registry.add("tn5250.system.mock.tls", () -> "false");
    }

    @AfterAll
    static void closeMockServer() {
        MOCK_SERVER.close();
    }

    private WebSocket open(CopyOnWriteArrayList<String> frames) throws Exception {
        WebSocket.Listener listener = new WebSocket.Listener() {
            @Override
            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                frames.add(data.toString());
                webSocket.request(1);
                return null;
            }
        };
        return HttpClient.newHttpClient().newWebSocketBuilder()
            .buildAsync(URI.create("ws://localhost:" + port + "/ws/terminal"), listener)
            .get(5, TimeUnit.SECONDS);
    }

    @Test
    void theSecondSessionIsRefused() throws Exception {
        var first = new CopyOnWriteArrayList<String>();
        var second = new CopyOnWriteArrayList<String>();
        WebSocket one = open(first);
        WebSocket two = open(second);
        try {
            one.sendText("{\"type\":\"CONNECT\",\"systemId\":\"mock\"}", true);
            await().atMost(Duration.ofSeconds(5)).until(() -> first.stream().anyMatch(f -> f.contains("CONNECTED")));

            two.sendText("{\"type\":\"CONNECT\",\"systemId\":\"mock\"}", true);
            await().atMost(Duration.ofSeconds(5)).until(() -> second.stream().anyMatch(f -> f.contains("Too many sessions")));
            assertTrue(second.stream().noneMatch(f -> f.contains("\"state\":\"CONNECTED\"")));
        } finally {
            one.sendClose(WebSocket.NORMAL_CLOSURE, "done");
            two.sendClose(WebSocket.NORMAL_CLOSURE, "done");
        }
    }
}
