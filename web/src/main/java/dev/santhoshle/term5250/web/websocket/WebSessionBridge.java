package dev.santhoshle.term5250.web.websocket;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import dev.santhoshle.term5250.core.api.SessionListener;
import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.event.KeyboardLockEvent;
import dev.santhoshle.term5250.core.event.ScreenUpdateEvent;
import dev.santhoshle.term5250.core.event.SessionStateEvent;
import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.ScreenCell;
import dev.santhoshle.term5250.web.model.CellDto;
import dev.santhoshle.term5250.web.model.TerminalMessage;

/**
 * Bridges one {@link dev.santhoshle.term5250.core.api.TerminalSession}'s listener callbacks
 * (which fire on the core module's own parser thread) to JSON frames on one browser
 * {@link WebSocketSession}. All sends are synchronized on the WebSocketSession instance since
 * Spring only allows one thread at a time to write to a given session.
 */
public class WebSessionBridge implements SessionListener {

    private static final Logger log = LoggerFactory.getLogger(WebSessionBridge.class);

    private final WebSocketSession wsSession;
    private final String systemName;
    private final ObjectMapper objectMapper;

    // Previous snapshot used to compute the dirty-cell diff; null means "no frame sent yet",
    // which is the signal to send every cell on the next update.
    private final AtomicReference<TerminalScreen> previousScreen = new AtomicReference<>();
    private final Object frameLock = new Object();
    private volatile boolean keyboardLocked;

    public WebSessionBridge(WebSocketSession wsSession, String systemName, ObjectMapper objectMapper) {
        this.wsSession = wsSession;
        this.systemName = systemName;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onScreenUpdate(ScreenUpdateEvent event) {
        TerminalScreen screen = event.screen();
        // Updates arrive from the parser thread and from the caller's thread (local edits).
        // Diffing and sending in one step keeps the frames in the order of the diffs.
        synchronized (frameLock) {
            TerminalScreen previous = previousScreen.getAndSet(screen);
            List<CellDto> dirty = diff(previous, screen);
            CursorPosition cursor = screen.getCursor();
            send(TerminalMessage.ScreenUpdate.of(screen.getRows(), screen.getCols(), dirty,
                cursor.row(), cursor.col(), keyboardLocked));
        }
    }

    @Override
    public void onStateChange(SessionStateEvent event) {
        send(TerminalMessage.StateChange.of(event.newState().name(), systemName));
    }

    @Override
    public void onKeyboardLock(KeyboardLockEvent event) {
        this.keyboardLocked = event.locked();
        send(TerminalMessage.KeyboardState.of(event.locked()));
    }

    @Override
    public void onOperatorError(String message) {
        send(TerminalMessage.Notice.of(message));
    }

    @Override
    public void onError(Throwable error) {
        log.warn("Session error for ws session {}: {}", wsSession.getId(), error.toString());
        String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
        send(TerminalMessage.ErrorMessage.of(message));
    }

    private List<CellDto> diff(TerminalScreen previous, TerminalScreen current) {
        int rows = current.getRows();
        int cols = current.getCols();
        List<CellDto> dirty = new ArrayList<>();
        boolean fullFrame = previous == null || previous.getRows() != rows || previous.getCols() != cols;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                ScreenCell cell = current.getCell(r, c);
                if (fullFrame || !cell.equals(previous.getCell(r, c))) {
                    dirty.add(toDto(r, c, cell));
                }
            }
        }
        return dirty;
    }

    private static CellDto toDto(int row, int col, ScreenCell cell) {
        CellAttribute attr = cell.attribute();
        return new CellDto(row, col, String.valueOf(cell.character()), attr.displayColor().name(),
            "BLACK", false, attr.underline(), attr.reverseVideo());
    }

    private void send(TerminalMessage message) {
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
        } catch (IOException | IllegalStateException e) {
            // IllegalStateException: the browser closed between the isOpen() check and the send
            log.warn("Failed to send frame to ws session {}: {}", wsSession.getId(), e.getMessage());
        }
    }
}
