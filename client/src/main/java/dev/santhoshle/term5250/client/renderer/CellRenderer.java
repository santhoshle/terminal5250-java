package dev.santhoshle.term5250.client.renderer;

import javafx.geometry.VPos;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.ScreenCell;

/**
 * Draws a single {@link ScreenCell} onto a {@link GraphicsContext}.
 */
public final class CellRenderer {

    private CellRenderer() {
    }

    public static void draw(GraphicsContext gc, ScreenCell cell, double x, double y,
                             double width, double height, Font font, ColorScheme scheme) {
        CellAttribute attribute = cell.attribute();

        gc.setFill(scheme.mapBackground(attribute));
        gc.fillRect(x, y, width, height);

        char ch = cell.character();
        if (ch != ' ') {
            gc.setFill(scheme.mapForeground(attribute));
            gc.setFont(font);
            gc.setTextAlign(TextAlignment.LEFT);
            gc.setTextBaseline(VPos.CENTER);
            gc.fillText(String.valueOf(ch), x, y + height / 2.0);
        }

        if (attribute.underline()) {
            gc.setStroke(scheme.mapForeground(attribute));
            gc.setLineWidth(1);
            gc.strokeLine(x, y + height - 1, x + width, y + height - 1);
        }
    }

    /** Draws a filled cursor block with the cell's character re-drawn on top for legibility. */
    public static void drawCursor(GraphicsContext gc, ScreenCell cell, double x, double y,
                                   double width, double height, Font font, ColorScheme scheme) {
        gc.setFill(scheme.cursorColor());
        gc.fillRect(x, y, width, height);

        char ch = cell.character();
        if (ch != ' ') {
            gc.setFill(scheme.background());
            gc.setFont(font);
            gc.setTextAlign(TextAlignment.LEFT);
            gc.setTextBaseline(VPos.CENTER);
            gc.fillText(String.valueOf(ch), x, y + height / 2.0);
        }
    }
}
