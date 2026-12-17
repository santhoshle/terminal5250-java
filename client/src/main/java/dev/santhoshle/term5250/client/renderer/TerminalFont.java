package dev.santhoshle.term5250.client.renderer;

import javafx.scene.text.Font;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Resolves the terminal display font: "IBM 3270" if actually installed on the host OS,
 * otherwise "Courier New". JavaFX's {@code Font.font(name, size)} silently substitutes a
 * default font when the requested family is missing rather than throwing, so the only
 * reliable way to detect availability is an explicit lookup in {@link Font#getFamilies()}.
 */
public final class TerminalFont {

    private static final Logger LOG = LoggerFactory.getLogger(TerminalFont.class);

    public static final String PREFERRED_FAMILY = "IBM 3270";
    public static final String FALLBACK_FAMILY = "Courier New";

    private TerminalFont() {
    }

    public static String resolveFamily() {
        if (Font.getFamilies().contains(PREFERRED_FAMILY)) {
            return PREFERRED_FAMILY;
        }
        LOG.debug("Font family '{}' not installed, falling back to '{}'", PREFERRED_FAMILY, FALLBACK_FAMILY);
        return FALLBACK_FAMILY;
    }

    public static Font load(double size) {
        return Font.font(resolveFamily(), size);
    }
}
