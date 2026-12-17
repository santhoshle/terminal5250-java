package dev.santhoshle.term5250.core.session;

import dev.santhoshle.term5250.core.api.TerminalSession;

/**
 * Creates independent terminal sessions, each wired to its own network/parser executor.
 */
public final class SessionManager {

    public TerminalSession createSession() {
        return new DefaultTerminalSession();
    }
}
