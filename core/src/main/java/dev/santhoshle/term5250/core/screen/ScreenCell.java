package dev.santhoshle.term5250.core.screen;

/**
 * A single character cell in the terminal screen buffer.
 */
public record ScreenCell(char character, CellAttribute attribute) {
}
