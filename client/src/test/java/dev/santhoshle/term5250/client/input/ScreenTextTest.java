package dev.santhoshle.term5250.client.input;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.ScreenBuffer;

class ScreenTextTest {

    private static TerminalScreen screenWith(String... lines) {
        ScreenBuffer buffer = new ScreenBuffer(24, 80);
        for (int row = 0; row < lines.length; row++) {
            for (int col = 0; col < lines[row].length(); col++) {
                buffer.setCell(buffer.address(row, col), lines[row].charAt(col), CellAttribute.NORMAL);
            }
        }
        return buffer.snapshot(List.of());
    }

    @Test
    void copiesARectangleWithTrailingBlanksRemoved() {
        TerminalScreen screen = screenWith("Name  BOB", "Pass  ***");

        assertEquals("Name\nPass", ScreenText.copy(screen, 0, 0, 1, 5));
        assertEquals("BOB\n***", ScreenText.copy(screen, 0, 6, 1, 20));
    }

    @Test
    void cornersMayBeInAnyOrderAndAreClamped() {
        TerminalScreen screen = screenWith("abcdef");

        assertEquals("cde", ScreenText.copy(screen, 0, 4, 0, 2));
        assertEquals("abcdef", ScreenText.copy(screen, -5, -5, 0, 500));
    }

    @Test
    void hiddenFieldCharactersAreNotCopied() {
        ScreenBuffer buffer = new ScreenBuffer(24, 80);
        CellAttribute hidden = new CellAttribute(false, false, false,
            CellAttribute.Color.GREEN, false, false, false, true);
        buffer.setCell(buffer.address(0, 0), 's', hidden);

        assertEquals("", ScreenText.copy(buffer.snapshot(List.of()), 0, 0, 0, 5));
    }

    @Test
    void pasteSplitsLinesAndCleansControlCharacters() {
        assertEquals(List.of("a b", "c"), ScreenText.pasteLines("a\tb\r\nc\n"));
        assertEquals(List.of("one"), ScreenText.pasteLines("one"));
        assertEquals(List.of("x\u0001y".replace("\u0001", "")), ScreenText.pasteLines("x\u0001y"));
    }
}
