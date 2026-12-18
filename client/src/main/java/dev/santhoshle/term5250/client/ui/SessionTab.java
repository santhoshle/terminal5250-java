package dev.santhoshle.term5250.client.ui;

import java.util.function.Consumer;

import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Tab;
import javafx.scene.layout.BorderPane;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.client.renderer.ColorScheme;
import dev.santhoshle.term5250.client.session.FxSessionBridge;
import dev.santhoshle.term5250.core.api.TerminalSession;
import dev.santhoshle.term5250.core.config.SessionConfig;
import dev.santhoshle.term5250.core.event.SessionStateEvent;
import dev.santhoshle.term5250.core.session.SessionState;

/**
 * A single tab: one {@link TerminalPane} bound to one independent {@link TerminalSession}.
 */
public final class SessionTab extends Tab {

    private static final Logger LOG = LoggerFactory.getLogger(SessionTab.class);

    private final TerminalSession session;
    private final TerminalPane terminalPane;
    private final SessionConfig config;
    private final FxSessionBridge bridge;

    private SessionState state = SessionState.DISCONNECTED;
    private boolean keyboardLocked;
    private String operatorError;
    private Consumer<SessionTab> onChanged = tab -> {
    };

    public SessionTab(TerminalSession session, SessionConfig config, ColorScheme colorScheme,
                       double fontSize, boolean cursorBlink) {
        super(config.host());
        this.session = session;
        this.config = config;
        this.terminalPane = new TerminalPane(colorScheme, fontSize, cursorBlink);
        this.terminalPane.setSession(session);
        this.terminalPane.setOnCursorMoved(cursor -> onChanged.accept(this));

        setContent(new BorderPane(terminalPane));
        setClosable(true);

        this.bridge = new FxSessionBridge(
            screen -> {
                operatorError = null;
                terminalPane.applyScreen(screen);
            },
            this::handleStateChange,
            this::handleKeyboardLock,
            this::handleError,
            message -> {
                operatorError = message;
                onChanged.accept(this);
            }
        );
        session.addListener(bridge);
        // The session is already connected by the time the tab exists, so read the current
        // values; the listener only reports what changes from here on.
        this.state = session.getState();
        this.keyboardLocked = session.isKeyboardLocked();
        terminalPane.applyScreen(session.getScreen());
        updateTitle();

        setOnCloseRequest(e -> close());
        setOnSelectionChanged(e -> {
            if (isSelected()) {
                terminalPane.requestInputFocus();
            }
        });
    }

    public void setOnChanged(Consumer<SessionTab> onChanged) {
        this.onChanged = onChanged == null ? tab -> {
        } : onChanged;
    }

    public TerminalSession getSession() {
        return session;
    }

    public TerminalPane getTerminalPane() {
        return terminalPane;
    }

    public SessionConfig getConfig() {
        return config;
    }

    public SessionState getState() {
        return state;
    }

    public boolean isKeyboardLocked() {
        return keyboardLocked;
    }

    /** Why the last key was refused, or null. */
    public String getOperatorError() {
        return operatorError;
    }

    /** Disconnects the session and releases rendering resources; safe to call more than once. */
    public void close() {
        session.removeListener(bridge);
        session.disconnect();
        terminalPane.dispose();
    }

    private void handleStateChange(SessionStateEvent event) {
        this.state = event.newState();
        updateTitle();
        LOG.info("Session to {} changed state {} -> {}", config.host(), event.previousState(), event.newState());
        onChanged.accept(this);
    }

    private void updateTitle() {
        boolean lost = state == SessionState.DISCONNECTED || state == SessionState.ERROR;
        setText(lost ? config.host() + " (disconnected)" : config.host());
    }

    private void handleKeyboardLock(boolean locked) {
        this.keyboardLocked = locked;
        onChanged.accept(this);
    }

    private void handleError(Throwable error) {
        LOG.warn("Session error on {}", config.host(), error);
        Alert alert = new Alert(AlertType.ERROR);
        alert.setTitle("Session Error");
        alert.setHeaderText("Error on session " + config.host());
        alert.setContentText(error.getMessage() != null ? error.getMessage() : error.toString());
        alert.showAndWait();
    }
}
