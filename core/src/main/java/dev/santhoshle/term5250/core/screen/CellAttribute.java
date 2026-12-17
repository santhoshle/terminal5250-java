package dev.santhoshle.term5250.core.screen;

/**
 * Decoded 5250 display/field attribute state applied to a screen cell.
 */
public record CellAttribute(
    boolean protectedField,
    boolean numeric,
    boolean modifiedDataTag,
    Color displayColor,
    boolean reverseVideo,
    boolean underline,
    boolean blink,
    boolean nonDisplay
) {

    public static final CellAttribute NORMAL =
        new CellAttribute(true, false, false, Color.GREEN, false, false, false, false);

    /**
     * Decodes a 5250 screen attribute byte (0x20-0x3F). Bits 4-3 select the color group
     * and bits 2-0 the presentation: bit0 = reverse image, bit1 = high intensity (which
     * selects the alternate color of the group, or blink for red), bit2 = underline, and
     * all three set = nondisplay. Per the 5250 color mapping:
     * <pre>
     *   0x20-0x27  green  / white (high intensity)
     *   0x28-0x2F  red    / red blink
     *   0x30-0x37  turquoise / yellow   (column separators are not modeled)
     *   0x38-0x3F  pink   / blue
     * </pre>
     * The returned attribute is unprotected output; field flags are applied separately
     * via {@link #withField(boolean, boolean, boolean)} for input fields.
     */
    public static CellAttribute fromDisplayAttribute(int attributeByte) {
        int group = (attributeByte & 0x18) >> 3;
        int presentation = attributeByte & 0x07;
        boolean nonDisplay = presentation == 0x07;
        boolean reverse = !nonDisplay && (presentation & 0x01) != 0;
        boolean highIntensity = !nonDisplay && (presentation & 0x02) != 0;
        boolean underline = !nonDisplay && (presentation & 0x04) != 0;

        Color color = switch (group) {
            case 0 -> highIntensity ? Color.WHITE : Color.GREEN;
            case 1 -> Color.RED;
            case 2 -> highIntensity ? Color.YELLOW : Color.TURQUOISE;
            default -> highIntensity ? Color.BLUE : Color.PINK;
        };
        boolean blink = group == 1 && highIntensity;

        return new CellAttribute(true, false, false, color, reverse, underline, blink, nonDisplay);
    }

    /** Returns a copy of this attribute carrying the given input-field flags. */
    public CellAttribute withField(boolean protectedField, boolean numeric, boolean modifiedDataTag) {
        return new CellAttribute(protectedField, numeric, modifiedDataTag, displayColor,
            reverseVideo, underline, blink, nonDisplay);
    }

    public enum Color {
        GREEN, WHITE, RED, TURQUOISE, YELLOW, PINK, BLUE
    }
}
