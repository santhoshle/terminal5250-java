package dev.santhoshle.term5250.web.model;

/**
 * Wire representation of a single screen cell sent to the browser. {@code bg} is always
 * "BLACK" here; when {@code reverse} is true the browser swaps fg/bg itself for rendering,
 * mirroring how the desktop client's CellRenderer handles reverse video.
 */
public record CellDto(int r, int c, String ch, String fg, String bg, boolean bold, boolean underline, boolean reverse) {
}
