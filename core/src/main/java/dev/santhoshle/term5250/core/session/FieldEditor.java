package dev.santhoshle.term5250.core.session;

import dev.santhoshle.term5250.core.api.ScreenField;
import dev.santhoshle.term5250.core.codec.EbcdicConverter;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.FieldMap;
import dev.santhoshle.term5250.core.screen.FieldMap.Pending;
import dev.santhoshle.term5250.core.screen.ScreenBuffer;

/**
 * Local editing rules: where the cursor moves and what typing may change. Only unprotected
 * fields can be modified, and an edit never crosses a field boundary.
 *
 * <p>A right-adjusted field is justified on Field Exit. If it was typed into and left some
 * other way (Tab, arrows, mouse, an AID key), it is justified then, so the host never
 * receives a number sitting at the left of its field.
 */
final class FieldEditor {

    private final ScreenBuffer buffer;
    private final FieldMap fields;

    private final CodePage codePage;
    private boolean autoEnterRequested;
    private String error;

    FieldEditor(ScreenBuffer buffer, FieldMap fields, CodePage codePage) {
        this.buffer = buffer;
        this.fields = fields;
        this.codePage = codePage;
    }

    /** True if a key completed an auto-enter field, so Enter should follow. */
    boolean autoEnterRequested() {
        return autoEnterRequested;
    }

    /** Why the last key was refused, or null. */
    String error() {
        return error;
    }

    /**
     * Checks the rules that block Enter. If one fails, moves the cursor to the offending
     * field and returns false with {@link #error()} set.
     */
    boolean readyForEnter() {
        ScreenField current = inputFieldAt(cursorAddress());
        if (current != null && fields.isPending(start(current), Pending.EXIT)) {
            error = "Press Field Exit to leave this field";
            return false;
        }
        for (ScreenField field : fields.getFields()) {
            if (field.isProtected()) {
                continue;
            }
            if (field.getFormat().mandatoryEnter() && !field.isModified()) {
                error = "This field is mandatory: enter a value";
            } else if (field.isModified() && partlyFilled(field)) {
                error = "Fill the whole field or leave it empty";
            } else {
                continue;
            }
            moveTo(start(field));
            return false;
        }
        return true;
    }

    /**
     * Types {@code text} at the cursor, moving to the next input field when one fills up.
     * Stops at the first character that is not allowed where the cursor is. In a signed
     * numeric field, '-' and '+' act as Field Minus and Field Plus.
     *
     * @return true if at least one character was entered
     */
    boolean type(String text) {
        boolean changed = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            int cursor = cursorAddress();
            ScreenField field = inputFieldAt(cursor);
            if (field == null) {
                break;
            }
            if (fields.isPending(start(field), Pending.FULL) && offsetIn(field, cursor) == dataLength(field) - 1) {
                error = "Field is full: press Field Exit";
                break;
            }
            if (field.getFormat().monocase()) {
                ch = Character.toUpperCase(ch);
            }
            if (field.getFormat().signedNumeric() && (ch == '-' || ch == '+')) {
                exitField(field, cursor, ch == '-');
                changed = true;
                if (autoEnterRequested) {
                    break;
                }
                continue;
            }
            if (offsetIn(field, cursor) >= dataLength(field) || !isAllowed(field, ch)) {
                break;
            }
            buffer.setCell(cursor, ch, field.getAttribute());
            markModified(field);
            fields.setPending(start(field), Pending.ADJUST, field.getFormat().rightAdjusted());
            fields.setPending(start(field), Pending.EXIT, field.getFormat().fieldExitRequired());
            changed = true;
            if (offsetIn(field, cursor) < dataLength(field) - 1) {
                moveTo(cursor + 1);
            } else if (field.getFormat().fieldExitRequired()) {
                fields.setPending(start(field), Pending.FULL, true);
            } else {
                moveTo(fields.nextUnprotectedFrom(cursor));
                if (field.getFormat().autoEnter()) {
                    autoEnterRequested = true;
                    break;
                }
            }
        }
        return changed;
    }

    /** Moves the cursor, right-adjusting the field it leaves if that is still owed. */
    void moveTo(int address) {
        ScreenField from = inputFieldAt(cursorAddress());
        buffer.setCursor(address);
        if (from != null) {
            fields.setPending(start(from), Pending.FULL, false);
            ScreenField to = inputFieldAt(cursorAddress());
            if (to == null || start(to) != start(from)) {
                adjustIfPending(from);
            }
        }
    }

    /** Right-adjusts every field still owed it; called before field data goes to the host. */
    void adjustPendingFields() {
        for (ScreenField field : fields.getFields()) {
            adjustIfPending(field);
        }
    }

    void apply(EditKey key) {
        int cursor = cursorAddress();
        int cols = buffer.getCols();
        ScreenField field = inputFieldAt(cursor);
        switch (key) {
            case TAB -> moveTo(fields.nextUnprotectedFrom(cursor));
            case BACKTAB -> moveTo(field != null && offsetIn(field, cursor) > 0
                ? start(field)
                : fields.previousUnprotectedFrom(cursor));
            case LEFT -> moveTo(cursor - 1);
            case RIGHT -> moveTo(cursor + 1);
            case UP -> moveTo(cursor - cols);
            case DOWN -> moveTo(cursor + cols);
            case HOME -> {
                int home = fields.firstUnprotectedAddress();
                moveTo(Math.max(home, 0));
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
            case FIELD_EXIT, FIELD_PLUS -> {
                if (field != null) {
                    exitField(field, cursor, false);
                }
            }
            case FIELD_MINUS -> {
                if (field != null && field.isNumeric()) {
                    exitField(field, cursor, true);
                } else {
                    error = "Field Minus is only valid in a numeric field";
                }
            }
            case RESET -> {
                // handled by the session, which owns the keyboard lock
            }
        }
    }

    /** Removes the character at {@code address}, shifting the rest of the field left. */
    private void deleteAt(ScreenField field, int address) {
        if (offsetIn(field, address) >= dataLength(field)) {
            return;
        }
        int last = start(field) + dataLength(field) - 1;
        int from = start(field) + offsetIn(field, address);
        for (int a = from; a < last; a++) {
            buffer.setCell(a, charAt(a + 1), field.getAttribute());
        }
        buffer.setCell(last, ' ', field.getAttribute());
        markModified(field);
    }

    /**
     * Field Exit: erases from the cursor to the end of the field, right-adjusts it, applies
     * the sign and moves to the next input field. A mandatory-fill field that would be left
     * partly filled is not exited.
     */
    private void exitField(ScreenField field, int cursor, boolean negative) {
        int offset = offsetIn(field, cursor);
        // A full Field Exit required field keeps its last character: the cursor is still on it.
        int from = fields.isPending(start(field), Pending.FULL) && offset == dataLength(field) - 1
            ? dataLength(field)
            : offset;
        if (field.getFormat().mandatoryFill() && from > 0 && from < dataLength(field)) {
            error = "Fill the whole field or leave it empty";
            return;
        }
        for (int i = from; i < field.getLength(); i++) {
            buffer.setCell(start(field) + i, ' ', field.getAttribute());
        }
        if (field.getFormat().rightAdjusted()) {
            rightAdjust(field);
        }
        if (field.getFormat().signedNumeric()) {
            buffer.setCell(start(field) + field.getLength() - 1, negative ? '-' : ' ', field.getAttribute());
        } else if (negative) {
            overpunch(field);
        }
        markModified(field);
        fields.setPending(start(field), Pending.ADJUST, false);
        fields.setPending(start(field), Pending.EXIT, false);
        fields.setPending(start(field), Pending.FULL, false);
        buffer.setCursor(fields.nextUnprotectedFrom(cursor));
        autoEnterRequested = field.getFormat().autoEnter();
    }

    /** Flags a numeric-only value as negative by giving its last digit EBCDIC zone D. */
    private void overpunch(ScreenField field) {
        for (int i = field.getLength() - 1; i >= 0; i--) {
            char ch = charAt(start(field) + i);
            if (ch != ' ') {
                if (ch >= '0' && ch <= '9') {
                    char negated = EbcdicConverter.toUnicode((byte) (0xD0 | (ch - '0')), codePage);
                    buffer.setCell(start(field) + i, negated, field.getAttribute());
                }
                return;
            }
        }
    }

    private void adjustIfPending(ScreenField field) {
        if (fields.isPending(start(field), Pending.ADJUST)) {
            rightAdjust(field);
            markModified(field);
            fields.setPending(start(field), Pending.ADJUST, false);
        }
    }

    private boolean partlyFilled(ScreenField field) {
        if (!field.getFormat().mandatoryFill()) {
            return false;
        }
        String data = field.getValue().substring(0, dataLength(field));
        return data.indexOf(' ') >= 0 && !data.isBlank();
    }

    /** Shifts the data to the right of the field and fills the space in front of it. */
    private void rightAdjust(ScreenField field) {
        int length = dataLength(field);
        int end = length;
        while (end > 0 && charAt(start(field) + end - 1) == ' ') {
            end--;
        }
        int shift = length - end;
        for (int i = length - 1; i >= 0; i--) {
            char ch = i >= shift ? charAt(start(field) + i - shift) : field.getFormat().fillCharacter();
            buffer.setCell(start(field) + i, ch, field.getAttribute());
        }
    }

    /** Positions that take data: all of them, less the sign position of a signed field. */
    private static int dataLength(ScreenField field) {
        return field.getFormat().signedNumeric() ? field.getLength() - 1 : field.getLength();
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

    private static boolean isAllowed(ScreenField field, char ch) {
        if (!field.isNumeric()) {
            return true;
        }
        boolean digit = ch >= '0' && ch <= '9';
        if (field.getFormat().digitsOnly() || field.getFormat().signedNumeric()) {
            return digit || ch == ' ';
        }
        return digit || "+-,. ".indexOf(ch) >= 0;
    }
}
