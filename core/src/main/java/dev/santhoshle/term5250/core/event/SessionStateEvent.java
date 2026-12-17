package dev.santhoshle.term5250.core.event;

import dev.santhoshle.term5250.core.session.SessionState;

/**
 * Fired whenever the session transitions from one {@link SessionState} to another.
 */
public record SessionStateEvent(SessionState previousState, SessionState newState) {
}
