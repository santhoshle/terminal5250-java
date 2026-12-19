package dev.santhoshle.term5250.web.websocket;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import dev.santhoshle.term5250.core.api.TerminalSession;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.protocol.AidKey;
import dev.santhoshle.term5250.core.session.SessionManager;
import dev.santhoshle.term5250.web.config.SystemDefinition;
import dev.santhoshle.term5250.web.config.SystemRegistry;
import dev.santhoshle.term5250.web.config.WebAccessProperties;
import dev.santhoshle.term5250.web.dto.KeyInputDto;
import dev.santhoshle.term5250.web.model.TerminalMessage;

/**
 * One WebSocket connection at {@code /ws/terminal} = one independent {@link TerminalSession}.
 * No auto-connect on open; the browser must send a {@code CONNECT} message naming a
 * {@code systemId} that resolves via {@link SystemRegistry} — there is no code path here that
 * accepts a raw host/port from the client.
 */
@Component
public class TerminalWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TerminalWebSocketHandler.class);

    private final SystemRegistry systemRegistry;
    private final SessionManager sessionManager = new SessionManager();
    private final ObjectMapper objectMapper;

    // Backs the blocking TerminalSession.connect(...) call so it never runs on the WebSocket
    // message-handling thread. Owned directly (rather than as a separate @Bean) to avoid a
    // circular dependency with WebSocketConfig, which itself depends on this handler.
    private final Executor sessionExecutor = Executors.newCachedThreadPool(runnable -> {
        Thread t = new Thread(runnable, "tn5250-web-session-" + System.nanoTime());
        t.setDaemon(true);
        return t;
    });

    private final Map<String, TerminalSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<String, WebSessionBridge> activeBridges = new ConcurrentHashMap<>();

    private final WebAccessProperties access;

    public TerminalWebSocketHandler(SystemRegistry systemRegistry, ObjectMapper objectMapper,
                                     WebAccessProperties access) {
        this.access = access;
        this.systemRegistry = systemRegistry;
        this.objectMapper = objectMapper;
    }

    public int activeSessionCount() {
        return activeSessions.size();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession wsSession) throws IOException {
        sendFrame(wsSession, TerminalMessage.StateChange.of("DISCONNECTED", null));
    }

    @Override
    protected void handleTextMessage(WebSocketSession wsSession, TextMessage message) {
        try {
            KeyInputDto input = objectMapper.readValue(message.getPayload(), KeyInputDto.class);
            if (input.type() == null) {
                sendFrame(wsSession, TerminalMessage.ErrorMessage.of("Missing 'type' field"));
                return;
            }
            switch (input.type()) {
                case "CONNECT" -> handleConnect(wsSession, input);
                case "DISCONNECT" -> handleDisconnect(wsSession);
                case "AID" -> handleAid(wsSession, input);
                case "CHAR" -> handleChar(wsSession, input);
                case "EDIT" -> handleEdit(wsSession, input);
                case "CURSOR" -> handleCursor(wsSession, input);
                default -> sendFrame(wsSession, TerminalMessage.ErrorMessage.of("Unknown message type: " + input.type()));
            }
        } catch (Exception e) {
            // Top-level dispatch boundary: never let a malformed frame or a listener bug kill the socket.
            log.warn("Failed to process message on ws session {}: {}", wsSession.getId(), e.toString());
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("Malformed or unprocessable message"));
        }
    }

    private void handleConnect(WebSocketSession wsSession, KeyInputDto input) {
        Optional<SystemDefinition> system = input.systemId() != null
            ? systemRegistry.find(input.systemId())
            : Optional.empty();
        if (system.isEmpty()) {
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("Unknown system id: " + input.systemId()));
            return;
        }

        disconnectAndRemove(wsSession.getId());

        TerminalSession session = sessionManager.createSession();
        WebSessionBridge bridge = new WebSessionBridge(wsSession, system.get().displayName(), objectMapper);
        session.addListener(bridge);
        synchronized (activeSessions) {
            if (activeSessions.size() >= access.getMaxSessions()) {
                sendFrame(wsSession, TerminalMessage.ErrorMessage.of(
                    "Too many sessions are open; try again later"));
                return;
            }
            activeSessions.put(wsSession.getId(), session);
        }
        activeBridges.put(wsSession.getId(), bridge);

        // connect() blocks on the TCP handshake, so it must never run on this WebSocket
        // message-handling thread. The session itself fires CONNECTING/CONNECTED/ERROR
        // (via the bridge, already registered above) as it progresses through connect().
        CompletableFuture.runAsync(() -> {
            try {
                session.connect(system.get().toSessionConfig());
            } catch (IOException e) {
                log.debug("Connect failed for ws session {} system {}: {}", wsSession.getId(), system.get().id(), e.toString());
                // session already notified listeners (onError + STATE/ERROR) before rethrowing.
            }
        }, sessionExecutor);
    }

    private void handleDisconnect(WebSocketSession wsSession) {
        disconnectAndRemove(wsSession.getId());
        sendFrame(wsSession, TerminalMessage.StateChange.of("DISCONNECTED", null));
    }

    private void handleAid(WebSocketSession wsSession, KeyInputDto input) {
        TerminalSession session = activeSessions.get(wsSession.getId());
        if (session == null) {
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("No active session"));
            return;
        }
        try {
            session.sendKey(AidKey.valueOf(input.key()));
        } catch (IllegalArgumentException | NullPointerException e) {
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("Unknown AID key: " + input.key()));
        }
    }

    private void handleChar(WebSocketSession wsSession, KeyInputDto input) {
        TerminalSession session = activeSessions.get(wsSession.getId());
        if (session == null) {
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("No active session"));
            return;
        }
        if (input.fieldIndex() != null && input.value() != null) {
            session.setFieldValue(input.fieldIndex(), input.value());
        } else if (input.character() != null && !input.character().isEmpty()) {
            session.sendKeys(input.character());
        } else {
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("CHAR message requires 'char' or 'fieldIndex'+'value'"));
        }
    }

    private void handleEdit(WebSocketSession wsSession, KeyInputDto input) {
        TerminalSession session = activeSessions.get(wsSession.getId());
        if (session == null) {
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("No active session"));
            return;
        }
        try {
            session.edit(EditKey.valueOf(input.key()));
        } catch (IllegalArgumentException | NullPointerException e) {
            sendFrame(wsSession, TerminalMessage.ErrorMessage.of("Unknown edit key: " + input.key()));
        }
    }

    private void handleCursor(WebSocketSession wsSession, KeyInputDto input) {
        TerminalSession session = activeSessions.get(wsSession.getId());
        if (session != null && input.row() != null && input.col() != null) {
            session.moveCursor(input.row(), input.col());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession wsSession, CloseStatus status) {
        disconnectAndRemove(wsSession.getId());
    }

    private void disconnectAndRemove(String wsSessionId) {
        WebSessionBridge bridge = activeBridges.remove(wsSessionId);
        TerminalSession session = activeSessions.remove(wsSessionId);
        if (session != null) {
            // The socket is closing or being reused; nothing more should be sent for this session.
            session.removeListener(bridge);
            session.disconnect();
        }
    }

    private void sendFrame(WebSocketSession wsSession, TerminalMessage message) {
        if (!wsSession.isOpen()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(message);
            synchronized (wsSession) {
                if (wsSession.isOpen()) {
                    wsSession.sendMessage(new TextMessage(json));
                }
            }
        } catch (IOException e) {
            log.warn("Failed to send frame to ws session {}: {}", wsSession.getId(), e.getMessage());
        }
    }
}
