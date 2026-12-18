package dev.santhoshle.term5250.web.model;

import java.util.List;

/**
 * Server-to-browser WebSocket message shapes. The {@code type} field is the JSON
 * discriminator the frontend switches on.
 */
public sealed interface TerminalMessage
    permits TerminalMessage.ScreenUpdate, TerminalMessage.StateChange, TerminalMessage.ErrorMessage,
        TerminalMessage.KeyboardState, TerminalMessage.Notice {

    record ScreenUpdate(String type, int rows, int cols, List<CellDto> cells,
                         int cursorRow, int cursorCol, boolean keyboardLocked) implements TerminalMessage {
        public ScreenUpdate {
            type = "SCREEN_UPDATE";
        }

        public static ScreenUpdate of(int rows, int cols, List<CellDto> cells,
                                       int cursorRow, int cursorCol, boolean keyboardLocked) {
            return new ScreenUpdate(null, rows, cols, cells, cursorRow, cursorCol, keyboardLocked);
        }
    }

    record StateChange(String type, String state, String systemName) implements TerminalMessage {
        public StateChange {
            type = "STATE";
        }

        public static StateChange of(String state, String systemName) {
            return new StateChange(null, state, systemName);
        }
    }

    record KeyboardState(String type, boolean locked) implements TerminalMessage {
        public KeyboardState {
            type = "KEYBOARD";
        }

        public static KeyboardState of(boolean locked) {
            return new KeyboardState(null, locked);
        }
    }

    /** Why a key was refused; the session carries on. */
    record Notice(String type, String message) implements TerminalMessage {
        public Notice {
            type = "NOTICE";
        }

        public static Notice of(String message) {
            return new Notice(null, message);
        }
    }

    record ErrorMessage(String type, String message) implements TerminalMessage {
        public ErrorMessage {
            type = "ERROR";
        }

        public static ErrorMessage of(String message) {
            return new ErrorMessage(null, message);
        }
    }
}
