package dev.santhoshle.term5250.core.protocol;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 5250 Write-To-Display order bytes recognized while walking the order stream
 * (IBM 5250 Functions Reference, SA21-9247). Bytes 0x20-0x3F in the order stream are
 * screen attributes, and bytes from 0x40 up are EBCDIC display characters.
 */
public enum ScreenOrder {
    /** Start of Header: 1-byte length followed by header data. */
    SOH(0x01),
    /** Repeat to Address: row, col, character; inclusive of the target address. */
    RA(0x02),
    /** Erase to Address: row, col, length, attribute types; inclusive of the target address. */
    EA(0x03),
    /** Transparent Data: 2-byte length followed by data. */
    TD(0x10),
    /** Set Buffer Address: 1-based row, 1-based col. */
    SBA(0x11),
    /** Write Extended Attribute: type, value. */
    WEA(0x12),
    /** Insert Cursor: 1-based row, 1-based col. */
    IC(0x13),
    /** Move Cursor: 1-based row, 1-based col. */
    MC(0x14),
    /** Write to Display Structured Field: 2-byte length (inclusive) followed by data. */
    WDSF(0x15),
    /** Start Field: optional FFW and FCWs, attribute byte, 2-byte field length. */
    SF(0x1D);

    public final int code;

    ScreenOrder(int code) {
        this.code = code;
    }

    private static final Map<Integer, ScreenOrder> BY_CODE = new HashMap<>();

    static {
        for (ScreenOrder order : values()) {
            BY_CODE.put(order.code, order);
        }
    }

    public static Optional<ScreenOrder> fromCode(int code) {
        return Optional.ofNullable(BY_CODE.get(code & 0xFF));
    }
}
