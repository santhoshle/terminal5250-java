package dev.santhoshle.term5250.core.keyboard;

/**
 * Keys the terminal handles locally, without sending anything to the host.
 */
public enum EditKey {
    TAB,
    BACKTAB,
    LEFT,
    RIGHT,
    UP,
    DOWN,
    HOME,
    END,
    BACKSPACE,
    DELETE,
    /** Erases from the cursor to the end of the field and moves to the next field. */
    FIELD_EXIT,
    /** Field Exit that leaves a numeric value positive. */
    FIELD_PLUS,
    /** Field Exit that makes a numeric value negative. */
    FIELD_MINUS,
    /** Unlocks the keyboard if the host never does. */
    RESET
}
