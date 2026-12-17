package dev.santhoshle.term5250.core.protocol;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Telnet options relevant to a TN5250 negotiation (RFC 854/855/1091/1205).
 */
public enum TelnetOption {
    TRANSMIT_BINARY(0),
    ECHO(1),
    SUPPRESS_GO_AHEAD(3),
    TERMINAL_TYPE(24),
    END_OF_RECORD(25),
    NEW_ENVIRON(39);

    public final int code;

    TelnetOption(int code) {
        this.code = code;
    }

    private static final Map<Integer, TelnetOption> BY_CODE = new HashMap<>();

    static {
        for (TelnetOption option : values()) {
            BY_CODE.put(option.code, option);
        }
    }

    public static Optional<TelnetOption> fromCode(int code) {
        return Optional.ofNullable(BY_CODE.get(code & 0xFF));
    }
}
