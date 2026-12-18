package dev.santhoshle.term5250.core.api;

import dev.santhoshle.term5250.core.event.KeyboardLockEvent;
import dev.santhoshle.term5250.core.event.ScreenUpdateEvent;
import dev.santhoshle.term5250.core.event.SessionStateEvent;

/**
 * Receives notifications from a {@link TerminalSession}. Callbacks for host-driven changes
 * fire synchronously on the session's internal parser thread ({@code tn5250-parser-0}); the
 * screen update for a local edit (typed text, {@code setFieldValue}) fires on the calling
 * thread. Implementations that update UI state must marshal to their own UI thread themselves.
 */
public interface SessionListener {

    void onScreenUpdate(ScreenUpdateEvent event);

    void onStateChange(SessionStateEvent event);

    void onKeyboardLock(KeyboardLockEvent event);

    void onError(Throwable error);

    /**
     * A key was refused by a rule of the screen, such as a mandatory field left empty. The
     * session stays usable; {@code message} is meant to be shown to the user.
     */
    default void onOperatorError(String message) {
    }
}
