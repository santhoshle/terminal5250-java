package dev.santhoshle.term5250.core.api;

import dev.santhoshle.term5250.core.keyboard.EditKey;
import java.io.IOException;

import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.config.SessionConfig;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.protocol.AidKey;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.session.SessionState;

/**
 * A single 5250 terminal session against an IBM i host. Implementations own a network
 * thread and a parser thread; {@link SessionListener} callbacks registered here fire
 * synchronously on the parser thread, so callers (JavaFX, Spring WebSocket handlers, etc.)
 * must marshal back to their own thread as needed.
 */
public interface TerminalSession {

    void connect(SessionConfig config) throws IOException;

    void disconnect();

    void sendKey(AidKey aid);

    /**
     * Types the given text at the cursor. Ignored outside input fields and while the
     * keyboard is locked.
     */
    void sendKeys(String text);

    /** Applies a local editing or cursor key. */
    void edit(EditKey key);

    /** Moves the cursor to a 0-based position, as a mouse click does. */
    void moveCursor(int row, int col);

    boolean isKeyboardLocked();

    void setFieldValue(int fieldIndex, String value);

    TerminalScreen getScreen();

    SessionState getState();

    void addListener(SessionListener listener);

    void removeListener(SessionListener listener);
}
