package dev.santhoshle.term5250.core.event;

import dev.santhoshle.term5250.core.api.TerminalScreen;

/**
 * Fired whenever the screen buffer changes after a Write-To-Display record is processed.
 * {@code screen} is an immutable snapshot; it will not reflect later mutations.
 */
public record ScreenUpdateEvent(TerminalScreen screen) {
}
