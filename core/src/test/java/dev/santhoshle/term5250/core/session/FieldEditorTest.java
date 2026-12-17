package dev.santhoshle.term5250.core.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.api.ScreenField;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.FieldMap;
import dev.santhoshle.term5250.core.screen.ScreenBuffer;

class FieldEditorTest {

    private final ScreenBuffer buffer = new ScreenBuffer(24, 80);
    private final FieldMap fields = new FieldMap();
    private FieldEditor editor;

    /** Two input fields: 4 characters at row 2, and 3 numeric characters at row 4. */
    @BeforeEach
    void setUp() {
        CellAttribute input = CellAttribute.NORMAL.withField(false, false, false);
        fields.startField(buffer.address(2, 9), input, 4);
        fields.startField(buffer.address(4, 9), CellAttribute.NORMAL.withField(false, true, false), 3);
        fields.finalize(buffer);
        buffer.setCursor(2, 10);
        editor = new FieldEditor(buffer, fields);
    }

    private List<ScreenField> current() {
        return fields.getFields();
    }

    @Test
    void fillingAFieldMovesToTheNextOne() {
        editor.type("user12");

        assertEquals("user", current().get(0).getValue());
        assertEquals("12 ", current().get(1).getValue());
        assertEquals(new CursorPosition(4, 12), buffer.getCursor());
    }

    @Test
    void typingOutsideAnInputFieldChangesNothing() {
        buffer.setCursor(0, 0);

        assertFalse(editor.type("x"));
        assertEquals(' ', buffer.getCell(0, 0).character());
    }

    @Test
    void numericFieldRejectsLetters() {
        buffer.setCursor(4, 10);

        assertFalse(editor.type("a"));
        assertFalse(current().get(1).isModified());
    }

    @Test
    void tabAndBacktabCycleThroughInputFields() {
        editor.apply(EditKey.TAB);
        assertEquals(new CursorPosition(4, 10), buffer.getCursor());
        editor.apply(EditKey.TAB);
        assertEquals(new CursorPosition(2, 10), buffer.getCursor());
        editor.apply(EditKey.BACKTAB);
        assertEquals(new CursorPosition(4, 10), buffer.getCursor());
        editor.apply(EditKey.RIGHT);
        editor.apply(EditKey.BACKTAB);
        assertEquals(new CursorPosition(4, 10), buffer.getCursor());
    }

    @Test
    void backspaceAndDeleteShiftOnlyWithinTheField() {
        editor.type("abc");
        editor.apply(EditKey.BACKSPACE);
        assertEquals("ab  ", current().get(0).getValue());

        editor.apply(EditKey.HOME);
        editor.apply(EditKey.DELETE);
        assertEquals("b   ", current().get(0).getValue());
    }

    @Test
    void fieldExitErasesTheRestAndAdvances() {
        editor.type("abc");
        editor.apply(EditKey.HOME);
        editor.apply(EditKey.RIGHT);
        editor.apply(EditKey.FIELD_EXIT);

        assertEquals("a   ", current().get(0).getValue());
        assertEquals(new CursorPosition(4, 10), buffer.getCursor());
    }
}
