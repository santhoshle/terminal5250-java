package dev.santhoshle.term5250.client.input;

import java.util.Optional;

import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.protocol.AidKey;

/**
 * Maps JavaFX {@link KeyEvent}s to 5250 {@link AidKey} actions. Physical PC keyboards have
 * no F13-F24, PA1-PA3, Help, Print, SysReq or Record-Backspace keys, so this mapper uses
 * modifier combinations to reach all 5250 AID values:
 * <pre>
 *   Enter                -&gt; ENTER
 *   Escape                -&gt; CLEAR
 *   Page Up / Page Down   -&gt; PAGE_UP / PAGE_DOWN
 *   Pause                 -&gt; SYS_REQ
 *   Alt+A                 -&gt; ATTN
 *   Ctrl+keypad + / -     -&gt; Field Plus / Field Minus (local)
 *   Print Screen          -&gt; PRINT
 *   Ctrl+Backspace        -&gt; RECORD_BS
 *   F1..F12               -&gt; F1..F12
 *   Shift+F1..F12         -&gt; F13..F24
 *   Ctrl+F1               -&gt; HELP
 *   Ctrl+F2 / F3 / F4      -&gt; PA1 / PA2 / PA3
 * </pre>
 */
public final class FxKeyboardMapper {

    private FxKeyboardMapper() {
    }

    /**
     * Keys handled locally. Check this before {@link #mapAid}, because Ctrl+Enter would
     * otherwise be read as Enter.
     */
    public static Optional<EditKey> mapEdit(KeyEvent event) {
        KeyCode code = event.getCode();
        if (event.isAltDown()) {
            return code == KeyCode.R ? Optional.of(EditKey.RESET) : Optional.empty();
        }
        if (event.isControlDown()) {
            return Optional.ofNullable(switch (code) {
                case ENTER -> EditKey.FIELD_EXIT;
                case ADD -> EditKey.FIELD_PLUS;
                case SUBTRACT -> EditKey.FIELD_MINUS;
                default -> null;
            });
        }
        return Optional.ofNullable(switch (code) {
            case TAB -> event.isShiftDown() ? EditKey.BACKTAB : EditKey.TAB;
            case LEFT, KP_LEFT -> EditKey.LEFT;
            case RIGHT, KP_RIGHT -> EditKey.RIGHT;
            case UP, KP_UP -> EditKey.UP;
            case DOWN, KP_DOWN -> EditKey.DOWN;
            case HOME -> EditKey.HOME;
            case END -> EditKey.END;
            case BACK_SPACE -> EditKey.BACKSPACE;
            case DELETE -> EditKey.DELETE;
            default -> null;
        });
    }

    public static Optional<AidKey> mapAid(KeyEvent event) {
        KeyCode code = event.getCode();
        boolean shift = event.isShiftDown();
        boolean ctrl = event.isControlDown();

        if (event.isAltDown() && !ctrl && code == KeyCode.A) {
            return Optional.of(AidKey.ATTN);
        }
        if (event.isAltDown() && !ctrl) {
            return Optional.empty(); // Alt shortcuts belong to the window (e.g. Alt+Enter)
        }
        if (ctrl && code == KeyCode.F1) {
            return Optional.of(AidKey.HELP);
        }
        if (ctrl && code == KeyCode.F2) {
            return Optional.of(AidKey.PA1);
        }
        if (ctrl && code == KeyCode.F3) {
            return Optional.of(AidKey.PA2);
        }
        if (ctrl && code == KeyCode.F4) {
            return Optional.of(AidKey.PA3);
        }
        if (ctrl && code == KeyCode.BACK_SPACE) {
            return Optional.of(AidKey.RECORD_BS);
        }

        AidKey plain = switch (code) {
            case F1 -> AidKey.F1; case F2 -> AidKey.F2; case F3 -> AidKey.F3; case F4 -> AidKey.F4;
            case F5 -> AidKey.F5; case F6 -> AidKey.F6; case F7 -> AidKey.F7; case F8 -> AidKey.F8;
            case F9 -> AidKey.F9; case F10 -> AidKey.F10; case F11 -> AidKey.F11; case F12 -> AidKey.F12;
            default -> null;
        };
        if (plain != null) {
            if (!shift) {
                return Optional.of(plain);
            }
            AidKey shifted = switch (plain) {
                case F1 -> AidKey.F13; case F2 -> AidKey.F14; case F3 -> AidKey.F15; case F4 -> AidKey.F16;
                case F5 -> AidKey.F17; case F6 -> AidKey.F18; case F7 -> AidKey.F19; case F8 -> AidKey.F20;
                case F9 -> AidKey.F21; case F10 -> AidKey.F22; case F11 -> AidKey.F23; case F12 -> AidKey.F24;
                default -> plain;
            };
            return Optional.of(shifted);
        }

        return switch (code) {
            case ENTER -> Optional.of(AidKey.ENTER);
            case ESCAPE -> Optional.of(AidKey.CLEAR);
            case PAGE_UP -> Optional.of(AidKey.PAGE_UP);
            case PAGE_DOWN -> Optional.of(AidKey.PAGE_DOWN);
            case PAUSE -> Optional.of(AidKey.SYS_REQ);
            case PRINTSCREEN -> Optional.of(AidKey.PRINT);
            default -> Optional.empty();
        };
    }

    /** True if this KEY_TYPED character represents a printable char that should be typed into a field. */
    public static boolean isPrintable(String character) {
        if (character == null || character.isEmpty()) {
            return false;
        }
        char c = character.charAt(0);
        return !Character.isISOControl(c) && c != KeyEvent.CHAR_UNDEFINED.charAt(0);
    }
}
