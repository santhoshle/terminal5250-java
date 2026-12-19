package dev.santhoshle.term5250.client.ui;

import java.util.function.Consumer;

import javafx.animation.AnimationTimer;
import javafx.geometry.Bounds;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

import dev.santhoshle.term5250.client.input.FxKeyboardMapper;
import dev.santhoshle.term5250.client.input.ScreenText;
import dev.santhoshle.term5250.client.renderer.CellRenderer;
import dev.santhoshle.term5250.client.renderer.ColorScheme;
import dev.santhoshle.term5250.client.renderer.TerminalFont;
import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.api.TerminalSession;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.ScreenCell;

/**
 * Canvas-based renderer for a single 5250 terminal screen. Redraws the full grid on every
 * screen update rather than tracking a dirty region, favoring correctness/simplicity over a
 * micro-optimization.
 */
public final class TerminalPane extends Region {

    private static final long CURSOR_BLINK_NANOS = 530_000_000L;

    private final Canvas canvas;
    private final AnimationTimer cursorTimer;

    private TerminalSession session;
    private TerminalScreen screen;
    private ColorScheme colorScheme;
    private Font font;
    private double cellWidth;
    private double cellHeight;
    private CursorPosition logicalCursor;
    private boolean cursorPhaseOn = true;
    private boolean blinkEnabled;
    private long lastToggleNanos;
    // Selected rectangle: the cell where the drag started and the cell it has reached.
    // How the grid is fitted into the pane: a uniform scale and the offset that centres it.
    private double scale = 1;
    private double offsetX;
    private double offsetY;
    private int[] selectionStart;
    private int[] selectionEnd;
    private Consumer<CursorPosition> onCursorMoved = c -> {
    };

    public TerminalPane(ColorScheme initialScheme, double fontSize, boolean cursorBlink) {
        this.colorScheme = initialScheme;
        this.blinkEnabled = cursorBlink;
        this.font = TerminalFont.load(fontSize);
        computeCellMetrics();

        canvas = new Canvas();
        getChildren().add(canvas);
        canvas.setFocusTraversable(true);
        canvas.setOnKeyPressed(this::handleKeyPressed);
        canvas.setOnKeyTyped(this::handleKeyTyped);
        canvas.setOnMousePressed(this::handleMousePressed);
        canvas.setOnMouseDragged(this::handleMouseDragged);
        canvas.setOnMouseReleased(this::handleMouseReleased);

        cursorTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (!blinkEnabled) {
                    return;
                }
                if (now - lastToggleNanos >= CURSOR_BLINK_NANOS) {
                    cursorPhaseOn = !cursorPhaseOn;
                    lastToggleNanos = now;
                    redraw();
                }
            }
        };
        cursorTimer.start();
    }

    public void setSession(TerminalSession session) {
        this.session = session;
    }

    public void applyScreen(TerminalScreen newScreen) {
        this.screen = newScreen;
        this.logicalCursor = newScreen.getCursor();
        this.cursorPhaseOn = true; // keep the cursor visible while it is moving
        onCursorMoved.accept(logicalCursor);
        redraw();
    }

    public void setOnCursorMoved(Consumer<CursorPosition> onCursorMoved) {
        this.onCursorMoved = onCursorMoved == null ? c -> {
        } : onCursorMoved;
    }

    public CursorPosition getCursorPosition() {
        return logicalCursor;
    }

    public void setColorScheme(ColorScheme colorScheme) {
        this.colorScheme = colorScheme;
        redraw();
    }

    public void setFontSize(double size) {
        this.font = TerminalFont.load(size);
        computeCellMetrics();
        requestLayout();
        redraw();
    }

    public void setCursorBlinkEnabled(boolean enabled) {
        this.blinkEnabled = enabled;
        this.cursorPhaseOn = true;
        redraw();
    }

    public void requestInputFocus() {
        canvas.requestFocus();
    }

    public void dispose() {
        cursorTimer.stop();
    }

    private void computeCellMetrics() {
        Text measure = new Text("W");
        measure.setFont(font);
        Bounds bounds = measure.getLayoutBounds();
        cellWidth = bounds.getWidth() > 0 ? Math.ceil(bounds.getWidth()) : font.getSize() * 0.6;
        cellHeight = bounds.getHeight() > 0 ? Math.ceil(bounds.getHeight()) : font.getSize() * 1.2;
    }

    @Override
    protected void layoutChildren() {
        double w = getWidth();
        double h = getHeight();
        if (canvas.getWidth() != w || canvas.getHeight() != h) {
            canvas.setWidth(w);
            canvas.setHeight(h);
        }
        canvas.relocate(0, 0);
        redraw();
    }

    private void redraw() {
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.setFill(colorScheme.background());
        gc.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());

        if (screen == null) {
            return;
        }

        int rows = screen.getRows();
        int cols = screen.getCols();
        fitGrid(rows, cols);
        gc.save();
        gc.translate(offsetX, offsetY);
        gc.scale(scale, scale);
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                ScreenCell cell = screen.getCell(r, c);
                CellRenderer.draw(gc, cell, c * cellWidth, r * cellHeight, cellWidth, cellHeight, font, colorScheme);
            }
        }

        if (selectionStart != null && selectionEnd != null) {
            int top = Math.min(selectionStart[0], selectionEnd[0]);
            int left = Math.min(selectionStart[1], selectionEnd[1]);
            int height = Math.abs(selectionStart[0] - selectionEnd[0]) + 1;
            int width = Math.abs(selectionStart[1] - selectionEnd[1]) + 1;
            gc.setFill(Color.rgb(90, 160, 255, 0.4));
            gc.fillRect(left * cellWidth, top * cellHeight, width * cellWidth, height * cellHeight);
        }

        if (logicalCursor != null && cursorPhaseOn) {
            int r = logicalCursor.row();
            int c = logicalCursor.col();
            if (r >= 0 && r < rows && c >= 0 && c < cols) {
                ScreenCell cell = screen.getCell(r, c);
                CellRenderer.drawCursor(gc, cell, c * cellWidth, r * cellHeight, cellWidth, cellHeight, font, colorScheme);
            }
        }
        gc.restore();
    }

    /** Scales the grid to the largest size that fits the pane, keeping the cell proportions. */
    private void fitGrid(int rows, int cols) {
        double gridWidth = cols * cellWidth;
        double gridHeight = rows * cellHeight;
        scale = Math.max(0.1, Math.min(canvas.getWidth() / gridWidth, canvas.getHeight() / gridHeight));
        offsetX = Math.max(0, (canvas.getWidth() - gridWidth * scale) / 2);
        offsetY = Math.max(0, (canvas.getHeight() - gridHeight * scale) / 2);
    }

    @Override
    protected double computePrefWidth(double height) {
        return (screen == null ? 80 : screen.getCols()) * cellWidth;
    }

    @Override
    protected double computePrefHeight(double width) {
        return (screen == null ? 24 : screen.getRows()) * cellHeight;
    }

    @Override
    protected double computeMinWidth(double height) {
        return 0;
    }

    @Override
    protected double computeMinHeight(double width) {
        return 0;
    }

    private void handleKeyPressed(KeyEvent event) {
        if (session == null) {
            return;
        }
        if (isCopy(event)) {
            copySelection();
            event.consume();
            return;
        }
        if (isPaste(event)) {
            paste();
            event.consume();
            return;
        }
        clearSelection();
        FxKeyboardMapper.mapEdit(event).ifPresentOrElse(key -> {
            session.edit(key);
            event.consume();
        }, () -> FxKeyboardMapper.mapAid(event).ifPresent(aid -> {
            session.sendKey(aid);
            event.consume();
        }));
    }

    private void handleKeyTyped(KeyEvent event) {
        if (session == null || (event.isAltDown() && !event.isControlDown())) {
            return; // Alt shortcuts must not type; AltGr (Ctrl+Alt) characters still do
        }
        String character = event.getCharacter();
        if (!FxKeyboardMapper.isPrintable(character)) {
            return;
        }
        session.sendKeys(character);
        event.consume();
    }

    private static boolean isCopy(KeyEvent event) {
        return event.isControlDown() && !event.isAltDown()
            && (event.getCode() == KeyCode.C || event.getCode() == KeyCode.INSERT);
    }

    private static boolean isPaste(KeyEvent event) {
        return (event.isControlDown() && !event.isAltDown() && event.getCode() == KeyCode.V)
            || (event.isShiftDown() && event.getCode() == KeyCode.INSERT);
    }

    /** Puts the selected rectangle on the clipboard and drops the selection. */
    private void copySelection() {
        if (screen != null && selectionStart != null && selectionEnd != null) {
            ClipboardContent content = new ClipboardContent();
            content.putString(ScreenText.copy(screen, selectionStart[0], selectionStart[1],
                selectionEnd[0], selectionEnd[1]));
            Clipboard.getSystemClipboard().setContent(content);
        }
        clearSelection();
    }

    /** Types the clipboard text at the cursor, one line per input field. */
    private void paste() {
        clearSelection();
        String text = Clipboard.getSystemClipboard().getString();
        if (text == null || text.isEmpty()) {
            return;
        }
        boolean first = true;
        for (String line : ScreenText.pasteLines(text)) {
            if (!first) {
                session.edit(EditKey.TAB);
            }
            session.sendKeys(line);
            first = false;
        }
    }

    private void clearSelection() {
        if (selectionStart != null) {
            selectionStart = null;
            selectionEnd = null;
            redraw();
        }
    }

    private int[] cellAt(MouseEvent event) {
        int rows = screen == null ? 1 : screen.getRows();
        int cols = screen == null ? 1 : screen.getCols();
        double x = (event.getX() - offsetX) / scale;
        double y = (event.getY() - offsetY) / scale;
        return new int[] {
            Math.max(0, Math.min((int) Math.floor(y / cellHeight), rows - 1)),
            Math.max(0, Math.min((int) Math.floor(x / cellWidth), cols - 1))
        };
    }

    private void handleMousePressed(MouseEvent event) {
        canvas.requestFocus();
        if (screen != null) {
            selectionStart = cellAt(event);
            selectionEnd = null;
            redraw();
        }
    }

    private void handleMouseDragged(MouseEvent event) {
        if (selectionStart != null) {
            selectionEnd = cellAt(event);
            redraw();
        }
    }

    /** A press and release on the same cell is a click, which moves the cursor. */
    private void handleMouseReleased(MouseEvent event) {
        if (selectionStart == null) {
            return;
        }
        int[] end = cellAt(event);
        if (end[0] == selectionStart[0] && end[1] == selectionStart[1]) {
            selectionStart = null;
            selectionEnd = null;
            if (session != null) {
                session.moveCursor(end[0], end[1]);
            }
            redraw();
        } else {
            selectionEnd = end;
            redraw();
        }
    }

    @Override
    public boolean isResizable() {
        return true;
    }
}
