package dev.santhoshle.term5250.core.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.api.ScreenField;

class FieldMapTest {

    private static CellAttribute field(boolean protectedField, boolean numeric) {
        return CellAttribute.fromDisplayAttribute(0x20).withField(protectedField, numeric, false);
    }

    @Test
    void parsesFieldCountPositionsAndAttributes() {
        ScreenBuffer buffer = new ScreenBuffer(3, 10);
        FieldMap fieldMap = new FieldMap();

        CellAttribute unprotectedNormal = field(false, false);
        CellAttribute protectedAttr = field(true, false);
        CellAttribute unprotectedNumeric = field(false, true);

        fieldMap.startField(0, unprotectedNormal);
        fieldMap.startField(5, protectedAttr);
        fieldMap.startField(10, unprotectedNumeric);

        buffer.setCell(1, 'H', unprotectedNormal);
        buffer.setCell(2, 'I', unprotectedNormal);
        buffer.setCell(3, ' ', unprotectedNormal);
        buffer.setCell(4, ' ', unprotectedNormal);

        buffer.setCell(6, 'T', protectedAttr);
        buffer.setCell(7, 'E', protectedAttr);
        buffer.setCell(8, 'S', protectedAttr);
        buffer.setCell(9, 'T', protectedAttr);

        buffer.setCell(11, 'X', unprotectedNumeric);

        fieldMap.finalize(buffer);

        List<ScreenField> fields = fieldMap.getFields();
        assertEquals(3, fields.size());

        ScreenField fieldA = fields.get(0);
        assertEquals(0, fieldA.getStartRow());
        assertEquals(1, fieldA.getStartCol());
        assertEquals(4, fieldA.getLength());
        assertFalse(fieldA.isProtected());
        assertEquals("HI  ", fieldA.getValue());

        ScreenField fieldB = fields.get(1);
        assertEquals(0, fieldB.getStartRow());
        assertEquals(6, fieldB.getStartCol());
        assertEquals(4, fieldB.getLength());
        assertTrue(fieldB.isProtected());
        assertEquals("TEST", fieldB.getValue());

        ScreenField fieldC = fields.get(2);
        assertEquals(1, fieldC.getStartRow());
        assertEquals(1, fieldC.getStartCol());
        assertEquals(19, fieldC.getLength());
        assertTrue(fieldC.isNumeric());
        assertFalse(fieldC.isProtected());
        assertTrue(fieldC.getValue().startsWith("X"));
    }

    @Test
    void explicitLengthOverridesDistanceToNextField() {
        ScreenBuffer buffer = new ScreenBuffer(3, 10);
        FieldMap fieldMap = new FieldMap();
        fieldMap.startField(0, field(false, false), 3);
        fieldMap.startField(20, field(false, false), 4);
        fieldMap.finalize(buffer);

        List<ScreenField> fields = fieldMap.getFields();
        assertEquals(3, fields.get(0).getLength());
        assertEquals(4, fields.get(1).getLength());
        assertEquals(1, fieldMap.firstUnprotectedAddress());
        assertFalse(fieldMap.fieldAt(5).isPresent());
    }

    @Test
    void fieldAtFindsContainingField() {
        ScreenBuffer buffer = new ScreenBuffer(3, 10);
        FieldMap fieldMap = new FieldMap();
        fieldMap.startField(0, field(false, false));
        fieldMap.startField(5, field(false, false));
        fieldMap.finalize(buffer);

        assertTrue(fieldMap.fieldAt(2).isPresent());
        assertEquals(1, fieldMap.fieldAt(2).get().getStartCol());
    }

    @Test
    void nextUnprotectedFromSkipsProtectedFields() {
        ScreenBuffer buffer = new ScreenBuffer(3, 10);
        FieldMap fieldMap = new FieldMap();
        fieldMap.startField(0, field(true, false)); // protected
        fieldMap.startField(5, field(false, false)); // unprotected
        fieldMap.finalize(buffer);

        int next = fieldMap.nextUnprotectedFrom(1);
        assertEquals(6, next);
    }
}
