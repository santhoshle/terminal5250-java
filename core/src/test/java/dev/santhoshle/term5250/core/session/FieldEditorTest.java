package dev.santhoshle.term5250.core.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.api.ScreenField;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.FieldFormat;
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
        editor = new FieldEditor(buffer, fields, CodePage.EBCDIC_037);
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

    /** Adds a 6-position field with the given format at row 6 and puts the cursor on it. */
    private void formattedField(int shift, int adjust) {
        FieldFormat format = new FieldFormat(shift, adjust);
        CellAttribute attr = CellAttribute.NORMAL.withField(false, format.numeric(), false);
        fields.startField(buffer.address(6, 9), attr, 6, format);
        fields.finalize(buffer);
        buffer.setCursor(6, 10);
    }

    private void optionField(int adjust, int options) {
        FieldFormat format = new FieldFormat(0, adjust, options);
        fields.startField(buffer.address(6, 9), CellAttribute.NORMAL.withField(false, false, false), 6, format);
        fields.finalize(buffer);
        buffer.setCursor(6, 10);
    }

    @Test
    void monocaseFieldUppercases() {
        optionField(0, 0x20);
        editor.type("abc");

        assertEquals("ABC   ", formattedValue());
    }

    @Test
    void fieldExitRequiredKeepsTheCursorInAFullField() {
        optionField(0, 0x40);
        editor.type("abcdefg");

        assertEquals("abcdef", formattedValue());
        assertEquals(new CursorPosition(6, 15), buffer.getCursor());
        assertFalse(editor.readyForEnter());
        assertNotNull(editor.error());

        editor.apply(EditKey.FIELD_EXIT);
        assertEquals("abcdef", formattedValue());
        assertEquals(new CursorPosition(2, 10), buffer.getCursor());
    }

    @Test
    void mandatoryEnterBlocksUntilTheFieldIsEntered() {
        optionField(0, 0x08);
        buffer.setCursor(2, 10);

        assertFalse(editor.readyForEnter());
        assertEquals(new CursorPosition(6, 10), buffer.getCursor());

        editor.type("x");
        assertTrue(editor.readyForEnter());
    }

    @Test
    void mandatoryFillRefusesAPartlyFilledField() {
        optionField(7, 0);
        editor.type("abc");

        editor.apply(EditKey.FIELD_EXIT);
        assertEquals(new CursorPosition(6, 13), buffer.getCursor());
        assertFalse(editor.readyForEnter());

        buffer.setCursor(6, 13);
        editor.type("def");
        assertTrue(editor.readyForEnter());
    }

    @Test
    void completingAnAutoEnterFieldAsksForEnter() {
        optionField(0, 0x80);
        editor.type("abcde");
        assertFalse(editor.autoEnterRequested());

        editor.type("f");
        assertTrue(editor.autoEnterRequested());
    }

    @Test
    void fieldMinusOverpunchesANumericOnlyField() {
        formattedField(3, 0);
        editor.type("12");
        editor.apply(EditKey.FIELD_MINUS);

        assertEquals("1K    ", formattedValue());
    }

    private String formattedValue() {
        return current().get(2).getValue();
    }

    @Test
    void fieldExitRightAdjustsWithZeroFill() {
        formattedField(0, 5);
        editor.type("42");
        editor.apply(EditKey.FIELD_EXIT);

        assertEquals("000042", formattedValue());
    }

    @Test
    void leavingARightAdjustedFieldJustifiesItOnce() {
        formattedField(3, 6);
        editor.type("42");
        editor.apply(EditKey.LEFT);
        assertEquals("42    ", formattedValue());

        editor.apply(EditKey.TAB);
        assertEquals("    42", formattedValue());
    }

    @Test
    void signedNumericKeepsTheLastPositionForTheSign() {
        formattedField(7, 0);
        assertFalse(editor.type("a"));

        editor.type("42-");
        assertEquals("   42-", formattedValue());
        assertEquals(new CursorPosition(2, 10), buffer.getCursor());
    }

    @Test
    void fieldExitClearsTheSign() {
        formattedField(7, 0);
        editor.type("7-");
        buffer.setCursor(6, 15);
        editor.apply(EditKey.FIELD_EXIT);

        assertEquals("    7 ", formattedValue());
    }

    @Test
    void fillingASignedFieldStopsBeforeTheSign() {
        formattedField(7, 0);
        editor.type("12345");

        assertEquals("12345 ", formattedValue());
        assertEquals(new CursorPosition(2, 10), buffer.getCursor());
    }

    @Test
    void digitsOnlyFieldRejectsPunctuation() {
        formattedField(5, 0);

        assertFalse(editor.type("-"));
    }
}
