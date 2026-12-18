package dev.santhoshle.term5250.client.session;

import java.util.function.Consumer;

import javafx.application.Platform;

import dev.santhoshle.term5250.core.api.SessionListener;
import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.event.KeyboardLockEvent;
import dev.santhoshle.term5250.core.event.ScreenUpdateEvent;
import dev.santhoshle.term5250.core.event.SessionStateEvent;

/**
 * {@link SessionListener} that marshals every callback onto the JavaFX Application Thread
 * via {@link Platform#runLater}, since core fires listener callbacks on its own internal
 * network/parser threads.
 */
public final class FxSessionBridge implements SessionListener {

    private final Consumer<TerminalScreen> onScreen;
    private final Consumer<SessionStateEvent> onState;
    private final Consumer<Boolean> onKeyboardLock;
    private final Consumer<Throwable> onError;
    private final Consumer<String> onOperatorError;

    public FxSessionBridge(Consumer<TerminalScreen> onScreen,
                            Consumer<SessionStateEvent> onState,
                            Consumer<Boolean> onKeyboardLock,
                            Consumer<Throwable> onError,
                            Consumer<String> onOperatorError) {
        this.onScreen = onScreen;
        this.onState = onState;
        this.onKeyboardLock = onKeyboardLock;
        this.onError = onError;
        this.onOperatorError = onOperatorError;
    }

    @Override
    public void onScreenUpdate(ScreenUpdateEvent event) {
        Platform.runLater(() -> onScreen.accept(event.screen()));
    }

    @Override
    public void onStateChange(SessionStateEvent event) {
        Platform.runLater(() -> onState.accept(event));
    }

    @Override
    public void onKeyboardLock(KeyboardLockEvent event) {
        Platform.runLater(() -> onKeyboardLock.accept(event.locked()));
    }

    @Override
    public void onOperatorError(String message) {
        Platform.runLater(() -> onOperatorError.accept(message));
    }

    @Override
    public void onError(Throwable error) {
        Platform.runLater(() -> onError.accept(error));
    }
}
