package dev.santhoshle.term5250.core.session;

import dev.santhoshle.term5250.core.api.ScreenField;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.FieldMap;
import dev.santhoshle.term5250.core.screen.ScreenBuffer;

/**
 * Local editing rules: where the cursor moves and what typing may change. Only unprotected
 * fields can be modified, and an edit never crosses a field boundary.
 */
final class FieldEditor {

    private final ScreenBuffer buffer;
    private final FieldMap fields;

    FieldEditor(ScreenBuffer buffer, FieldMap fields) {
        this.buffer = buffer;
        this.fields = fields;
    }

    /**
     * Types {@code text} at the cursor, moving to the next input field when one fills up.
     * Stops at the first character that is not allowed where the cursor is.
     *
     * @return true if at least one character was entered
     */
    boolean type(String text) {
        boolean changed = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            int cursor = cursorAddress();
            ScreenField field = inputFieldAt(cursor);
            if (field == null || (field.isNumeric() && !isNumericChar(ch))) {
                break;
            }
            buffer.setCell(cursor, ch, field.getAttribute());
            markModified(field);
            buffer.setCursor(offsetIn(field, cursor) == field.getLength() - 1
                ? fields.nextUnprotectedFrom(cursor)
                : cursor + 1);
            changed = true;
        }
        return changed;
    }

    void apply(EditKey key) {
        int cursor = cursorAddress();
        int cols = buffer.getCols();
        ScreenField field = inputFieldAt(cursor);
        switch (key) {
            case TAB -> buffer.setCursor(fields.nextUnprotectedFrom(cursor));
            case BACKTAB -> buffer.setCursor(field != null && offsetIn(field, cursor) > 0
                ? start(field)
                : fields.previousUnprotectedFrom(cursor));
            case LEFT -> buffer.setCursor(cursor - 1);
            case RIGHT -> buffer.setCursor(cursor + 1);
            case UP -> buffer.setCursor(cursor - cols);
            case DOWN -> buffer.setCursor(cursor + cols);
            case HOME -> {
                int home = fields.firstUnprotectedAddress();
                buffer.setCursor(Math.max(home, 0));
            }
            case END -> {
                if (field != null) {
                    int end = field.getLength();
                    while (end > 0 && charAt(start(field) + end - 1) == ' ') {
                        end--;
                    }
                    buffer.setCursor(start(field) + Math.min(end, field.getLength() - 1));
                }
            }
            case BACKSPACE -> {
                if (field != null && offsetIn(field, cursor) > 0) {
                    buffer.setCursor(cursor - 1);
                    deleteAt(field, cursorAddress());
                }
            }
            case DELETE -> {
                if (field != null) {
                    deleteAt(field, cursor);
                }
            }
            case FIELD_EXIT -> {
                if (field != null) {
                    for (int i = offsetIn(field, cursor); i < field.getLength(); i++) {
                        buffer.setCell(start(field) + i, ' ', field.getAttribute());
                    }
                    markModified(field);
                    buffer.setCursor(fields.nextUnprotectedFrom(cursor));
                }
            }
            case RESET -> {
                // handled by the session, which owns the keyboard lock
            }
        }
    }

    /** Removes the character at {@code address}, shifting the rest of the field left. */
    private void deleteAt(ScreenField field, int address) {
        int last = start(field) + field.getLength() - 1;
        int from = start(field) + offsetIn(field, address);
        for (int a = from; a < last; a++) {
            buffer.setCell(a, charAt(a + 1), field.getAttribute());
        }
        buffer.setCell(last, ' ', field.getAttribute());
        markModified(field);
    }

    private void markModified(ScreenField field) {
        StringBuilder value = new StringBuilder(field.getLength());
        for (int i = 0; i < field.getLength(); i++) {
            value.append(charAt(start(field) + i));
        }
        fields.markModified(start(field), value.toString());
    }

    private ScreenField inputFieldAt(int address) {
        return fields.fieldAt(address).filter(f -> !f.isProtected()).orElse(null);
    }

    private int cursorAddress() {
        CursorPosition cursor = buffer.getCursor();
        return buffer.address(cursor.row(), cursor.col());
    }

    private int start(ScreenField field) {
        return buffer.address(field.getStartRow(), field.getStartCol());
    }

    private int offsetIn(ScreenField field, int address) {
        return Math.floorMod(address - start(field), buffer.getRows() * buffer.getCols());
    }

    private char charAt(int address) {
        int wrapped = Math.floorMod(address, buffer.getRows() * buffer.getCols());
        return buffer.getCell(wrapped / buffer.getCols(), wrapped % buffer.getCols()).character();
    }

    private static boolean isNumericChar(char ch) {
        return (ch >= '0' && ch <= '9') || "+-,. ".indexOf(ch) >= 0;
    }
}
