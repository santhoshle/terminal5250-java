package dev.santhoshle.term5250.core.api;

import java.util.List;

import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.ScreenCell;

/**
 * A read-only view of a terminal screen (typically an immutable snapshot handed to
 * {@link SessionListener} callbacks).
 */
public interface TerminalScreen {

    int getRows();

    int getCols();

    ScreenCell getCell(int row, int col);

    List<ScreenField> getFields();

    CursorPosition getCursor();

    String getText(int row, int startCol, int length);

    String getScreenText();
}
