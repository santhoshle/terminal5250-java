package dev.santhoshle.term5250.web;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import dev.santhoshle.term5250.core.MockAs400Server;

/**
 * End-to-end: WebSocket CONNECT against a real (mocked) AS/400 yields a SCREEN_UPDATE frame.
 * Uses core's {@code MockAs400Server} test fixture, reused here via core's test-jar
 * (core/pom.xml gained a maven-jar-plugin test-jar execution; core's own source is untouched).
 * The mock server is started in a static field so its randomly assigned port is known before
 * {@link DynamicPropertySource} wires it into {@code tn5250.system.mock.*} at context startup —
 * static field initializers run during class loading, strictly before any JUnit/Spring
 * lifecycle callback, so there is no ordering race with @DynamicPropertySource.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Tag("integration")
class TerminalWebSocketIT {

    private static final MockAs400Server MOCK_SERVER = startMockServer();

    @LocalServerPort
    private int port;

    private static MockAs400Server startMockServer() {
        try {
            MockAs400Server server = new MockAs400Server();
            server.queueScreen(MockAs400Server.buildHelloScreen());
            return server;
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

    @Test
    void connectMessageYieldsScreenUpdateFrameWithinThreeSeconds() throws Exception {
        CompletableFuture<String> screenUpdateFrame = new CompletableFuture<>();

        WebSocket.Listener listener = new WebSocket.Listener() {
            private final StringBuilder buffer = new StringBuilder();

            @Override
            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                buffer.append(data);
                if (last) {
                    String frame = buffer.toString();
                    buffer.setLength(0);
                    if (frame.contains("\"type\":\"SCREEN_UPDATE\"") && !screenUpdateFrame.isDone()) {
                        screenUpdateFrame.complete(frame);
                    }
                }
                webSocket.request(1);
                return null;
            }
        };

        HttpClient httpClient = HttpClient.newHttpClient();
        WebSocket webSocket = httpClient.newWebSocketBuilder()
            .buildAsync(URI.create("ws://localhost:" + port + "/ws/terminal"), listener)
            .get(5, TimeUnit.SECONDS);

        try {
            webSocket.sendText("{\"type\":\"CONNECT\",\"systemId\":\"mock\"}", true);

            await().atMost(Duration.ofSeconds(3)).until(screenUpdateFrame::isDone);

            String frame = screenUpdateFrame.getNow(null);
            assertNotNull(frame);
            assertTrue(frame.contains("\"rows\":24"));
            assertTrue(frame.contains("\"cols\":80"));
        } finally {
            webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "test done");
        }
    }

    @Test
    void pageFromAnotherOriginCannotOpenTheSocket() {
        HttpClient httpClient = HttpClient.newHttpClient();
        var attempt = httpClient.newWebSocketBuilder()
            .header("Origin", "http://evil.example")
            .buildAsync(URI.create("ws://localhost:" + port + "/ws/terminal"), new WebSocket.Listener() {
            });

        var failure = org.junit.jupiter.api.Assertions.assertThrows(java.util.concurrent.ExecutionException.class,
            () -> attempt.get(5, TimeUnit.SECONDS));
        var handshake = (java.net.http.WebSocketHandshakeException) failure.getCause();
        org.junit.jupiter.api.Assertions.assertEquals(403, handshake.getResponse().statusCode());
    }
}
