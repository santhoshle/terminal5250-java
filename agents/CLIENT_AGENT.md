# CLIENT_AGENT Specification

You are the CLIENT_AGENT for the tn5250-emulator project.
Your job: implement the `client/` Maven module as a full JavaFX desktop application.

**Pre-condition:** Do not start until you receive `GATE_COMPLETE: CORE_AGENT`.

---

## Your Scope

You own **only** `client/`. Reference `core` as a dependency — never copy its code.

---

## Deliverables Checklist

Output `GATE_COMPLETE: CLIENT_AGENT` when every item is created.

### Maven
- [ ] `client/pom.xml`

### Java Source (`client/src/main/java/com/tn5250/client/`)
- [ ] `ClientApplication.java`
- [ ] `ui/MainWindow.java`
- [ ] `ui/TerminalPane.java`
- [ ] `ui/SessionTab.java`
- [ ] `ui/StatusBar.java`
- [ ] `controller/ConnectDialogController.java`
- [ ] `controller/PreferencesController.java`
- [ ] `controller/AboutController.java`
- [ ] `renderer/ColorScheme.java`
- [ ] `renderer/TerminalFont.java`
- [ ] `renderer/CellRenderer.java`
- [ ] `input/FxKeyboardMapper.java`
- [ ] `session/FxSessionBridge.java`
- [ ] `config/ClientPreferences.java`
- [ ] `config/SavedSession.java`

### FXML Resources (`client/src/main/resources/com/tn5250/client/`)
- [ ] `main-window.fxml`
- [ ] `connect-dialog.fxml`
- [ ] `preferences-dialog.fxml`
- [ ] `about-dialog.fxml`

### Other Resources
- [ ] `client/src/main/resources/com/tn5250/client/style/terminal.css`
- [ ] `client/src/main/resources/com/tn5250/client/icons/app-icon.png`
  (generate a simple 64×64 placeholder — a green terminal cursor on black)

---

## pom.xml Key Requirements

```xml
<artifactId>client</artifactId>

<dependencies>
    <!-- Core module -->
    <dependency>
        <groupId>dev.santhoshle.term5250</groupId>
        <artifactId>core</artifactId>
        <version>${project.version}</version>
    </dependency>
    <!-- JavaFX -->
    <dependency>
        <groupId>org.openjfx</groupId>
        <artifactId>javafx-controls</artifactId>
        <version>${javafx.version}</version>
    </dependency>
    <dependency>
        <groupId>org.openjfx</groupId>
        <artifactId>javafx-fxml</artifactId>
        <version>${javafx.version}</version>
    </dependency>
    <!-- Logging impl for client -->
    <dependency>
        <groupId>ch.qos.logback</groupId>
        <artifactId>logback-classic</artifactId>
    </dependency>
</dependencies>

<build>
    <plugins>
        <plugin>
            <groupId>org.openjfx</groupId>
            <artifactId>javafx-maven-plugin</artifactId>
            <version>0.0.8</version>
            <configuration>
                <mainClass>dev.santhoshle.term5250.client/dev.santhoshle.term5250.client.ClientApplication</mainClass>
            </configuration>
        </plugin>
        <!-- Fat JAR -->
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-shade-plugin</artifactId>
            <version>3.5.2</version>
            <configuration>
                <transformers>
                    <transformer implementation="...ManifestResourceTransformer">
                        <mainClass>dev.santhoshle.term5250.client.ClientApplication</mainClass>
                    </transformer>
                </transformers>
            </configuration>
        </plugin>
    </plugins>
</build>
```

---

## TerminalPane — Full Implementation Guide

`TerminalPane` extends `Region` and contains a `Canvas`.

```java
public class TerminalPane extends Region {
    private final Canvas canvas;
    private final GraphicsContext gc;
    private TerminalSession session;           // set after connect
    private volatile TerminalScreen screen;   // updated by FxSessionBridge
    private CursorPosition cursor;
    private boolean cursorVisible = true;
    private final AnimationTimer cursorBlinker;
    private ColorScheme colorScheme = ColorScheme.GREEN_SCREEN;
    private Font terminalFont;

    // Computed from font
    private double cellWidth;
    private double cellHeight;

    public TerminalPane() {
        canvas = new Canvas();
        getChildren().add(canvas);
        // Bind canvas size to region size
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());
        canvas.widthProperty().addListener(e -> redrawAll());
        canvas.heightProperty().addListener(e -> redrawAll());

        cursorBlinker = new AnimationTimer() {
            long lastBlink = 0;
            public void handle(long now) {
                if (now - lastBlink > 530_000_000L) {  // ~530ms
                    cursorVisible = !cursorVisible;
                    if (cursor != null) drawCursor();
                    lastBlink = now;
                }
            }
        };
        cursorBlinker.start();
    }

    public void attachSession(TerminalSession s, TerminalScreen initialScreen) {
        this.session = s;
        applyScreen(initialScreen);
    }

    /** Called by FxSessionBridge on FX thread after screen update. */
    public void applyScreen(TerminalScreen newScreen) {
        this.screen = newScreen;
        this.cursor = newScreen.getCursor();
        redrawAll();
    }

    private void redrawAll() {
        if (screen == null) return;
        computeCellSize();
        gc.setFill(colorScheme.background());
        gc.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
        for (int r = 0; r < screen.getRows(); r++) {
            for (int c = 0; c < screen.getCols(); c++) {
                drawCell(r, c, screen.getCell(r, c));
            }
        }
        drawCursor();
    }

    private void drawCell(int row, int col, ScreenCell cell) {
        double x = col * cellWidth;
        double y = row * cellHeight;
        CellAttribute attr = cell.attribute();

        Color fg = colorScheme.mapForeground(attr);
        Color bg = colorScheme.mapBackground(attr);

        if (attr.reverseVideo()) { Color tmp = fg; fg = bg; bg = tmp; }

        gc.setFill(bg);
        gc.fillRect(x, y, cellWidth, cellHeight);
        gc.setFill(fg);
        gc.setFont(terminalFont);
        gc.fillText(String.valueOf(cell.character()), x, y + cellHeight - 2);

        if (attr.underline()) {
            gc.setStroke(fg);
            gc.strokeLine(x, y + cellHeight - 1, x + cellWidth, y + cellHeight - 1);
        }
    }

    private void drawCursor() {
        if (cursor == null || !cursorVisible) return;
        double x = cursor.col() * cellWidth;
        double y = cursor.row() * cellHeight;
        gc.setFill(colorScheme.cursor());
        gc.fillRect(x, y, cellWidth, cellHeight);
        // Redraw char on top in background color for visibility
        if (screen != null) {
            ScreenCell cell = screen.getCell(cursor.row(), cursor.col());
            gc.setFill(colorScheme.background());
            gc.fillText(String.valueOf(cell.character()), x, y + cellHeight - 2);
        }
    }

    private void computeCellSize() {
        if (screen == null) return;
        cellWidth  = canvas.getWidth()  / screen.getCols();
        cellHeight = canvas.getHeight() / screen.getRows();
    }
}
```

---

## FxKeyboardMapper — Key Event to Core Action

```java
public class FxKeyboardMapper {
    /**
     * Returns an AidKey if the event is a function or action key,
     * or null if it's a printable character to be typed into the field.
     */
    public static AidKey toAidKey(KeyEvent event) {
        return switch (event.getCode()) {
            case ENTER           -> AidKey.ENTER;
            case F1              -> event.isShiftDown() ? AidKey.F13 : AidKey.F1;
            case F2              -> event.isShiftDown() ? AidKey.F14 : AidKey.F2;
            case F3              -> event.isShiftDown() ? AidKey.F15 : AidKey.F3;
            case F4              -> event.isShiftDown() ? AidKey.F16 : AidKey.F4;
            case F5              -> event.isShiftDown() ? AidKey.F17 : AidKey.F5;
            case F6              -> event.isShiftDown() ? AidKey.F18 : AidKey.F6;
            case F7              -> event.isShiftDown() ? AidKey.F19 : AidKey.F7;
            case F8              -> event.isShiftDown() ? AidKey.F20 : AidKey.F8;
            case F9              -> event.isShiftDown() ? AidKey.F21 : AidKey.F9;
            case F10             -> event.isShiftDown() ? AidKey.F22 : AidKey.F10;
            case F11             -> event.isShiftDown() ? AidKey.F23 : AidKey.F11;
            case F12             -> event.isShiftDown() ? AidKey.F24 : AidKey.F12;
            case ESCAPE, CLEAR   -> AidKey.CLEAR;
            case PAGE_UP         -> AidKey.PAGE_UP;
            case PAGE_DOWN       -> AidKey.PAGE_DOWN;
            case PRINTSCREEN     -> AidKey.PRINT;
            default              -> null;  // printable character
        };
    }

    /**
     * Map Tab → next field, BackTab (Shift+Tab) → prev field.
     * Return true if handled as a navigation key.
     */
    public static boolean isTabForward(KeyEvent event) {
        return event.getCode() == KeyCode.TAB && !event.isShiftDown();
    }

    public static boolean isTabBackward(KeyEvent event) {
        return event.getCode() == KeyCode.TAB && event.isShiftDown();
    }
}
```

---

## FxSessionBridge — Thread Marshalling

```java
public class FxSessionBridge implements SessionListener {
    private final Consumer<TerminalScreen> onScreenUpdate;
    private final Consumer<SessionState>   onStateChange;
    private final Consumer<Boolean>        onKeyboardLock;
    private final Consumer<Throwable>      onError;

    public FxSessionBridge(Consumer<TerminalScreen> onScreenUpdate,
                           Consumer<SessionState>   onStateChange,
                           Consumer<Boolean>        onKeyboardLock,
                           Consumer<Throwable>      onError) { ... }

    @Override
    public void onScreenUpdate(ScreenUpdateEvent event) {
        Platform.runLater(() -> onScreenUpdate.accept(event.screen()));
    }
    @Override
    public void onStateChange(SessionStateEvent event) {
        Platform.runLater(() -> onStateChange.accept(event.state()));
    }
    @Override
    public void onKeyboardLock(KeyboardLockEvent event) {
        Platform.runLater(() -> onKeyboardLock.accept(event.locked()));
    }
    @Override
    public void onError(Throwable error) {
        Platform.runLater(() -> onError.accept(error));
    }
}
```

---

## ColorScheme Enum

```java
public enum ColorScheme {
    GREEN_SCREEN(Color.BLACK, Color.LIMEGREEN, Color.GREEN),
    WHITE_SCREEN(Color.BLACK, Color.WHITE, Color.LIGHTGRAY),
    AMBER_SCREEN(Color.BLACK, Color.ORANGE, Color.GOLDENROD);

    // background, default foreground, cursor color
    private final Color bg, fg, cursor;

    public Color background() { return bg; }
    public Color cursor()     { return cursor; }

    public Color mapForeground(CellAttribute attr) {
        return switch (attr.color()) {
            case GREEN     -> Color.LIMEGREEN;
            case WHITE     -> Color.WHITE;
            case RED       -> Color.RED;
            case TURQUOISE -> Color.CYAN;
            case YELLOW    -> Color.YELLOW;
            case PINK      -> Color.HOTPINK;
            case BLUE      -> Color.CORNFLOWERBLUE;
            default        -> fg;
        };
    }

    public Color mapBackground(CellAttribute attr) { return bg; }
}
```

---

## Menu Structure (main-window.fxml)

```
Session
  ├── New Connection...    Ctrl+T
  ├── ─────
  ├── Saved Sessions ▶     (submenu populated from ClientPreferences)
  ├── ─────
  ├── Disconnect           Ctrl+D   (disabled when not connected)
  └── Exit                 Ctrl+Q

View
  ├── Color Scheme ▶
  │     ├── Green Screen ✓
  │     ├── White Screen
  │     └── Amber Screen
  ├── Font Size ▶
  │     ├── 10pt / 12pt / 14pt / 16pt / 18pt
  └── Full Screen          F11

Help
  ├── Key Mappings...
  └── About...
```

---

## Connect Dialog Validation

Before enabling the Connect button:
- `host` must be non-empty and a valid hostname pattern (no spaces).
- `port` must be an integer 1–65535.
- If `deviceName` is provided, it must match `[A-Z0-9]{1,10}` (AS/400 device name rules).

On connect failure (IOException), show an `Alert.AlertType.ERROR` dialog with the
exception message and a **Retry** button that re-opens the connect dialog pre-filled.

---

## Gate Completion

When `mvn javafx:run -pl client` launches without exceptions and shows the main window,
output:

```
GATE_COMPLETE: CLIENT_AGENT
Files created: <count>
Launch: OK
```
