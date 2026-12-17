package dev.santhoshle.term5250.core.screen;

import java.util.Arrays;
import java.util.List;

import dev.santhoshle.term5250.core.api.ScreenField;
import dev.santhoshle.term5250.core.api.TerminalScreen;

/**
 * An immutable snapshot of a terminal screen, safe to hand to listener callbacks and hold
 * onto after the live {@link ScreenBuffer} has moved on. Characters in nondisplay cells
 * (e.g. the sign-on password field) are replaced with blanks so they never reach a UI.
 */
public final class DefaultTerminalScreen implements TerminalScreen {

    private final int rows;
    private final int cols;
    private final ScreenCell[] cells;
    private final CursorPosition cursor;
    private final List<ScreenField> fields;

    public DefaultTerminalScreen(int rows, int cols, ScreenCell[] cells, CursorPosition cursor,
                                  List<ScreenField> fields) {
        this.rows = rows;
        this.cols = cols;
        this.cells = Arrays.copyOf(cells, cells.length);
        for (int i = 0; i < this.cells.length; i++) {
            ScreenCell cell = this.cells[i];
            if (cell.attribute().nonDisplay() && cell.character() != ' ') {
                this.cells[i] = new ScreenCell(' ', cell.attribute());
            }
        }
        this.cursor = cursor;
        this.fields = List.copyOf(fields);
    }

    @Override
    public int getRows() {
        return rows;
    }

    @Override
    public int getCols() {
        return cols;
    }

    @Override
    public ScreenCell getCell(int row, int col) {
        return cells[row * cols + col];
    }

    @Override
    public List<ScreenField> getFields() {
        return fields;
    }

    @Override
    public CursorPosition getCursor() {
        return cursor;
    }

    @Override
    public String getText(int row, int startCol, int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(cells[row * cols + startCol + i].character());
        }
        return sb.toString();
    }

    @Override
    public String getScreenText() {
        StringBuilder sb = new StringBuilder(rows * (cols + 1));
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                sb.append(cells[r * cols + c].character());
            }
            if (r < rows - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }
}
