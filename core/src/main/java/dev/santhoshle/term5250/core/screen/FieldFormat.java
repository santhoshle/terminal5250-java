package dev.santhoshle.term5250.core.screen;

/**
 * The parts of a 5250 Field Format Word that decide what may be typed into an input field and
 * how its contents are justified.
 *
 * @param shift  field shift/edit specification (low 3 bits of the first FFW byte)
 * @param adjust right-adjust/mandatory-fill specification (low 3 bits of the second FFW byte)
 * @param options the remaining bits of the second FFW byte (auto enter, monocase...)
 */
public record FieldFormat(int shift, int adjust, int options) {

    public static final FieldFormat NONE = new FieldFormat(0, 0, 0);

    private static final int SHIFT_NUMERIC_ONLY = 3;
    private static final int SHIFT_DIGITS_ONLY = 5;
    private static final int SHIFT_SIGNED_NUMERIC = 7;
    private static final int ADJUST_ZERO_FILL = 5;
    private static final int ADJUST_BLANK_FILL = 6;
    private static final int ADJUST_MANDATORY_FILL = 7;
    private static final int OPTION_AUTO_ENTER = 0x80;
    private static final int OPTION_FIELD_EXIT_REQUIRED = 0x40;
    private static final int OPTION_MONOCASE = 0x20;
    private static final int OPTION_MANDATORY_ENTER = 0x08;

    public FieldFormat(int shift, int adjust) {
        this(shift, adjust, 0);
    }

    public static FieldFormat fromFfw(int ffw1, int ffw2) {
        return new FieldFormat(ffw1 & 0x07, ffw2 & 0x07, ffw2 & 0xF8);
    }

    public boolean numeric() {
        return shift == SHIFT_NUMERIC_ONLY || digitsOnly() || signedNumeric();
    }

    public boolean digitsOnly() {
        return shift == SHIFT_DIGITS_ONLY;
    }

    /** The last position of such a field holds the sign and takes no data. */
    public boolean signedNumeric() {
        return shift == SHIFT_SIGNED_NUMERIC;
    }

    public boolean rightAdjusted() {
        return signedNumeric() || adjust == ADJUST_ZERO_FILL || adjust == ADJUST_BLANK_FILL;
    }

    /** The field must be left empty or filled completely. */
    public boolean mandatoryFill() {
        return adjust == ADJUST_MANDATORY_FILL;
    }

    /** Completing the field presses Enter. */
    public boolean autoEnter() {
        return (options & OPTION_AUTO_ENTER) != 0;
    }

    /** The cursor stays in the field until Field Exit, even when it is full. */
    public boolean fieldExitRequired() {
        return (options & OPTION_FIELD_EXIT_REQUIRED) != 0;
    }

    public boolean monocase() {
        return (options & OPTION_MONOCASE) != 0;
    }

    /** Enter is refused until something has been entered in the field. */
    public boolean mandatoryEnter() {
        return (options & OPTION_MANDATORY_ENTER) != 0;
    }

    public char fillCharacter() {
        return adjust == ADJUST_ZERO_FILL ? '0' : ' ';
    }
}
