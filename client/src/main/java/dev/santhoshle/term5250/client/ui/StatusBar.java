package dev.santhoshle.term5250.client.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.session.SessionState;

/**
 * Bottom status strip showing the active tab's host, connection state and cursor position.
 */
public final class StatusBar extends HBox {

    private final Label hostLabel = new Label("Not connected");
    private final Label stateLabel = new Label(SessionState.DISCONNECTED.toString());
    private final Label cursorLabel = new Label("");
    private final Label messageLabel = new Label("");

    public StatusBar() {
        setSpacing(16);
        setPadding(new Insets(4, 8, 4, 8));
        getStyleClass().add("status-bar");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        getChildren().addAll(hostLabel, messageLabel, spacer, stateLabel, cursorLabel);
    }

    public void setHost(String host) {
        hostLabel.setText(host == null || host.isBlank() ? "Not connected" : host);
    }

    public void setState(SessionState state, boolean keyboardLocked) {
        stateLabel.setText(keyboardLocked ? state + " (locked)" : state.toString());
    }

    public void setCursorPosition(CursorPosition cursor) {
        cursorLabel.setText(cursor == null ? "" : "Row %d Col %d".formatted(cursor.row() + 1, cursor.col() + 1));
    }

    /** Shows why a key was refused; null removes the message. */
    public void setMessage(String message) {
        messageLabel.setText(message == null ? "" : message);
    }

    public void clear() {
        setMessage(null);
        setHost(null);
        setState(SessionState.DISCONNECTED, false);
        setCursorPosition(null);
    }
}
