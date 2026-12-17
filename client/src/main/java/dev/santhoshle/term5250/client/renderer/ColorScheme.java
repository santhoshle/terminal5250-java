package dev.santhoshle.term5250.client.renderer;

import javafx.scene.paint.Color;

import dev.santhoshle.term5250.core.screen.CellAttribute;

/**
 * Named foreground/background palettes for the terminal display. Background is always
 * black across every scheme (matches genuine 5250 hardware); the scheme only changes the
 * default (plain-green-attribute) foreground tint and the block-cursor color.
 */
public enum ColorScheme {
    GREEN_SCREEN(Color.BLACK, Color.LIMEGREEN, Color.GREEN),
    WHITE_SCREEN(Color.BLACK, Color.WHITE, Color.LIGHTGRAY),
    AMBER_SCREEN(Color.BLACK, Color.ORANGE, Color.GOLDENROD);

    private final Color background;
    private final Color defaultForeground;
    private final Color cursorColor;

    ColorScheme(Color background, Color defaultForeground, Color cursorColor) {
        this.background = background;
        this.defaultForeground = defaultForeground;
        this.cursorColor = cursorColor;
    }

    public Color background() {
        return background;
    }

    public Color cursorColor() {
        return cursorColor;
    }

    /** The color the cell's character glyph should be drawn in. */
    public Color mapForeground(CellAttribute attribute) {
        Color textColor = colorFor(attribute.displayColor());
        return attribute.reverseVideo() ? background : textColor;
    }

    /** The fill color for the cell's background rectangle. */
    public Color mapBackground(CellAttribute attribute) {
        Color textColor = colorFor(attribute.displayColor());
        return attribute.reverseVideo() ? textColor : background;
    }

    private Color colorFor(CellAttribute.Color color) {
        return switch (color) {
            case GREEN -> defaultForeground;
            case WHITE -> Color.WHITE;
            case RED -> Color.RED;
            case TURQUOISE -> Color.CYAN;
            case YELLOW -> Color.YELLOW;
            case PINK -> Color.HOTPINK;
            case BLUE -> Color.CORNFLOWERBLUE;
        };
    }
}
