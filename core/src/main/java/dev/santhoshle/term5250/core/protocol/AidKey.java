package dev.santhoshle.term5250.core.protocol;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 5250 Attention Identifier (AID) byte values sent to the host to indicate which key
 * ended the current input cycle. {@link #SYS_REQ} is not a real AID byte: TN5250 signals
 * System Request with the SRQ flag in the GDS header, and the session handles it that way.
 * {@link #ATTN} works the same way, with the ATN flag.
 */
public enum AidKey {
    ENTER(0xF1),
    HELP(0xF3),
    PAGE_UP(0xF4),
    PAGE_DOWN(0xF5),
    CLEAR(0xBD),
    PRINT(0xF6),
    RECORD_BS(0xF8),
    SYS_REQ(0xF0),
    /** Attention; the value is only an identifier, it is never sent. */
    ATTN(0x00),
    PA1(0x6C),
    PA2(0x6E),
    PA3(0x6B),
    F1(0x31), F2(0x32), F3(0x33), F4(0x34),
    F5(0x35), F6(0x36), F7(0x37), F8(0x38),
    F9(0x39), F10(0x3A), F11(0x3B), F12(0x3C),
    F13(0xB1), F14(0xB2), F15(0xB3), F16(0xB4),
    F17(0xB5), F18(0xB6), F19(0xB7), F20(0xB8),
    F21(0xB9), F22(0xBA), F23(0xBB), F24(0xBC);

    public final int code;

    AidKey(int code) {
        this.code = code;
    }

    private static final Map<Integer, AidKey> BY_CODE = new HashMap<>();

    static {
        for (AidKey key : values()) {
            BY_CODE.put(key.code, key);
        }
    }

    public static Optional<AidKey> fromCode(int code) {
        return Optional.ofNullable(BY_CODE.get(code & 0xFF));
    }
}
