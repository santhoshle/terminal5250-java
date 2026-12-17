package dev.santhoshle.term5250.core.event;

/**
 * Fired whenever the keyboard lock state changes. {@code reason} is a short human-readable
 * explanation (e.g. "waiting for host response") and may be empty.
 */
public record KeyboardLockEvent(boolean locked, String reason) {
}
