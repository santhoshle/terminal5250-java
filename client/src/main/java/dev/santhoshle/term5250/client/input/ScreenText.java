package dev.santhoshle.term5250.client.input;

import java.util.ArrayList;
import java.util.List;

import dev.santhoshle.term5250.core.api.TerminalScreen;

/**
 * Turns screen regions into clipboard text and clipboard text into keystrokes. Free of any
 * JavaFX types so it can be tested without a toolkit.
 */
public final class ScreenText {

    private ScreenText() {
    }

    /**
     * The text of a rectangle of cells, one line per row with trailing blanks removed. The
     * corners may be given in any order and are clamped to the screen. Characters of hidden
     * fields are already blank in a screen snapshot, so they are never copied.
     */
    public static String copy(TerminalScreen screen, int row1, int col1, int row2, int col2) {
        int top = clamp(Math.min(row1, row2), screen.getRows());
        int bottom = clamp(Math.max(row1, row2), screen.getRows());
        int left = clamp(Math.min(col1, col2), screen.getCols());
        int right = clamp(Math.max(col1, col2), screen.getCols());
        StringBuilder text = new StringBuilder();
        for (int row = top; row <= bottom; row++) {
            if (row > top) {
                text.append('\n');
            }
            text.append(screen.getText(row, left, right - left + 1).stripTrailing());
        }
        return text.toString();
    }

    /**
     * Splits pasted text into the lines to type, one input field each. Tabs become blanks and
     * other control characters are dropped.
     */
    public static List<String> pasteLines(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\\R", -1)) {
            StringBuilder clean = new StringBuilder(line.length());
            for (char ch : line.toCharArray()) {
                if (ch == '\t') {
                    clean.append(' ');
                } else if (!Character.isISOControl(ch)) {
                    clean.append(ch);
                }
            }
            lines.add(clean.toString());
        }
        if (lines.size() > 1 && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1); // a trailing newline does not start another field
        }
        return lines;
    }

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(value, size - 1));
    }
}
