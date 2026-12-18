package dev.santhoshle.term5250.core.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class AidKeyTest {

    private static final Map<AidKey, Integer> EXPECTED = new EnumMap<>(AidKey.class);

    static {
        EXPECTED.put(AidKey.ENTER, 0xF1);
        EXPECTED.put(AidKey.HELP, 0xF3);
        EXPECTED.put(AidKey.PAGE_UP, 0xF4);
        EXPECTED.put(AidKey.PAGE_DOWN, 0xF5);
        EXPECTED.put(AidKey.CLEAR, 0xBD);
        EXPECTED.put(AidKey.PRINT, 0xF6);
        EXPECTED.put(AidKey.RECORD_BS, 0xF8);
        EXPECTED.put(AidKey.SYS_REQ, 0xF0);
        EXPECTED.put(AidKey.ATTN, 0x00);
        EXPECTED.put(AidKey.PA1, 0x6C);
        EXPECTED.put(AidKey.PA2, 0x6E);
        EXPECTED.put(AidKey.PA3, 0x6B);
        EXPECTED.put(AidKey.F1, 0x31);
        EXPECTED.put(AidKey.F2, 0x32);
        EXPECTED.put(AidKey.F3, 0x33);
        EXPECTED.put(AidKey.F4, 0x34);
        EXPECTED.put(AidKey.F5, 0x35);
        EXPECTED.put(AidKey.F6, 0x36);
        EXPECTED.put(AidKey.F7, 0x37);
        EXPECTED.put(AidKey.F8, 0x38);
        EXPECTED.put(AidKey.F9, 0x39);
        EXPECTED.put(AidKey.F10, 0x3A);
        EXPECTED.put(AidKey.F11, 0x3B);
        EXPECTED.put(AidKey.F12, 0x3C);
        EXPECTED.put(AidKey.F13, 0xB1);
        EXPECTED.put(AidKey.F14, 0xB2);
        EXPECTED.put(AidKey.F15, 0xB3);
        EXPECTED.put(AidKey.F16, 0xB4);
        EXPECTED.put(AidKey.F17, 0xB5);
        EXPECTED.put(AidKey.F18, 0xB6);
        EXPECTED.put(AidKey.F19, 0xB7);
        EXPECTED.put(AidKey.F20, 0xB8);
        EXPECTED.put(AidKey.F21, 0xB9);
        EXPECTED.put(AidKey.F22, 0xBA);
        EXPECTED.put(AidKey.F23, 0xBB);
        EXPECTED.put(AidKey.F24, 0xBC);
    }

    @Test
    void everyAidKeyMatchesItsDocumentedByteValue() {
        assertEquals(EXPECTED.size(), AidKey.values().length, "expected table is missing some AidKey constants");
        for (AidKey key : AidKey.values()) {
            assertEquals(EXPECTED.get(key), key.code, "unexpected code for " + key);
        }
    }

    @Test
    void fromCodeResolvesEveryKnownValue() {
        for (Map.Entry<AidKey, Integer> entry : EXPECTED.entrySet()) {
            assertTrue(AidKey.fromCode(entry.getValue()).isPresent(), "fromCode failed for " + entry.getKey());
            assertEquals(entry.getKey(), AidKey.fromCode(entry.getValue()).get());
        }
    }

    @Test
    void fromCodeIsEmptyForUnknownByte() {
        assertTrue(AidKey.fromCode(0x01).isEmpty());
    }
}
