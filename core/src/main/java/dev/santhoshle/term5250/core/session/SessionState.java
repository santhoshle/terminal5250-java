package dev.santhoshle.term5250.core.session;

/**
 * Lifecycle states of a {@link dev.santhoshle.term5250.core.api.TerminalSession}.
 */
public enum SessionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}
