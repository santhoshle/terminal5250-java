package dev.santhoshle.term5250.client.ui;

import java.util.function.Consumer;

import javafx.animation.AnimationTimer;
import javafx.geometry.Bounds;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

import dev.santhoshle.term5250.client.input.FxKeyboardMapper;
import dev.santhoshle.term5250.client.renderer.CellRenderer;
import dev.santhoshle.term5250.client.renderer.ColorScheme;
import dev.santhoshle.term5250.client.renderer.TerminalFont;
import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.api.TerminalSession;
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
        canvas.setOnMouseClicked(this::handleMouseClicked);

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
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                ScreenCell cell = screen.getCell(r, c);
                CellRenderer.draw(gc, cell, c * cellWidth, r * cellHeight, cellWidth, cellHeight, font, colorScheme);
            }
        }

        if (logicalCursor != null && cursorPhaseOn) {
            int r = logicalCursor.row();
            int c = logicalCursor.col();
            if (r >= 0 && r < rows && c >= 0 && c < cols) {
                ScreenCell cell = screen.getCell(r, c);
                CellRenderer.drawCursor(gc, cell, c * cellWidth, r * cellHeight, cellWidth, cellHeight, font, colorScheme);
            }
        }
    }

    private void handleKeyPressed(KeyEvent event) {
        if (session == null) {
            return;
        }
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

    private void handleMouseClicked(MouseEvent event) {
        canvas.requestFocus();
        if (session != null && screen != null) {
            session.moveCursor((int) (event.getY() / cellHeight), (int) (event.getX() / cellWidth));
        }
    }

    @Override
    public boolean isResizable() {
        return true;
    }
}
