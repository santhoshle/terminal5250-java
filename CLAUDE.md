# TN5250 Terminal Emulator — CLAUDE.md

> **AI Agent Initialization Document for Claude Code CLI**
> The project is **already built** (version `0.1.0-alpha`, all three modules).
> This file describes the code as it stands and the rules for changing it.
> Where this file and the code disagree, check the code and fix this file.
> **Priority:** desktop client first, then web client. Open issues are in §7.

---

## 1. Project Identity

| Field        | Value                                                                |
|--------------|----------------------------------------------------------------------|
| Artifact ID  | `tn5250-emulator`                                                    |
| Group ID     | `dev.santhoshle.term5250`                                                         |
| Purpose      | Modern IBM i (AS/400) 5250 terminal emulator                         |
| Reference    | https://github.com/tn5250j/tn5250j                                   |
| Java minimum | 17 (LTS) — use records, sealed classes, pattern matching where clean |
| Build        | Maven 3.9+, multi-module, `packaging=pom` at root                   |
| License      | Apache 2.0                                                           |

---

## 2. Repository Layout

```
tn5250-emulator/
├── CLAUDE.md                          ← this file
├── AGENTS.md                          ← sub-agent role contracts
├── agents/
│   ├── CORE_AGENT.md                  ← core sub-agent spec
│   ├── CLIENT_AGENT.md                ← JavaFX sub-agent spec
│   └── WEB_AGENT.md                   ← web sub-agent spec
├── pom.xml                            ← root BOM + module declarations
├── core/
│   ├── pom.xml
│   └── src/
│       ├── main/java/dev/santhoshle/term5250/core/
│       └── test/java/dev/santhoshle/term5250/core/
├── client/
│   ├── pom.xml
│   └── src/
│       ├── main/java/dev/santhoshle/term5250/client/
│       └── main/resources/dev/santhoshle/term5250/client/
└── web/
    ├── pom.xml
    └── src/
        ├── main/java/dev/santhoshle/term5250/web/
        ├── main/resources/
        └── test/java/dev/santhoshle/term5250/web/
```

---

## 3. Dependency Versions (Pin These Exactly)

```xml
<!-- Java -->
<java.version>17</java.version>

<!-- JavaFX -->
<javafx.version>21.0.3</javafx.version>

<!-- Spring Boot (web module only) -->
<spring.boot.version>3.3.0</spring.boot.version>

<!-- Logging -->
<slf4j.version>2.0.13</slf4j.version>
<logback.version>1.5.6</logback.version>

<!-- Testing -->
<junit.version>5.10.2</junit.version>
<mockito.version>5.11.0</mockito.version>
<awaitility.version>4.2.1</awaitility.version>

<!-- Utility -->
<lombok.version>1.18.32</lombok.version>
```

Root `pom.xml` must use `<dependencyManagement>` for all versions.
No version numbers in child `pom.xml` files — only in root BOM.

---

## 4. Module Dependency Graph

```
core  ←─────────── client  (depends on core)
  ↑
  └─────────────── web     (depends on core; Spring Boot fat jar)
```

- `core` has **zero** Spring, **zero** JavaFX, **zero** servlet dependencies.
- `client` depends on `core` + `javafx-controls` + `javafx-fxml`.
- `web` depends on `core` + `spring-boot-starter-web` + `spring-boot-starter-websocket` + Thymeleaf.

---

## 5. Agent Specs

The modules were first generated from `AGENTS.md` and `agents/*.md`. Those files
are background only; they have not been updated with later changes.

---

## 6. Build, Test, Run

```
mvn clean package                                  # build and unit tests
mvn clean package -Dsurefire.excludedGroups=       # also run @Tag("integration") tests
java -jar client/target/tn5250-client-0.1.0-alpha.jar
java -jar web/target/tn5250-web-0.1.0-alpha.jar    # http://localhost:8085/
```

JavaFX artifacts are pinned to the `win` classifier, so the client jar is Windows only.

---

## 7. Status and Open Issues

Updated 2026-12-17. Verified against `MockAs400Server` only; not yet verified against
a real IBM i since the editing and connection fixes of that date. The browser
JavaScript has no tests and has not been run in a browser.

**Core**
- Mandatory entry/fill and field-exit-required are checked on Enter only, not on
  function keys (the SOH command-key mask is not parsed).
- Not implemented: Dup, insert mode, Read Immediate, windows (WDSF), extended attributes.
- Code pages 273, 280, 284, 285, 297 are unverified (280 is Italy; its comment is wrong).
- Warning logs can include raw screen data; snapshots keep hidden field values.
- `KeyboardMap`, `TelnetOption`, `ScreenOrder` appear unused.

**Client**
- No automated tests for the JavaFX classes (only `ScreenText` and preferences are tested).
- 24x80 only (27x132 is not selectable). The screen scales to the window; Alt+Enter is
  Full Screen (F11 goes to the host).
- `font.name` ignored; blink not drawn.

**Web**
- No built-in HTTPS: use `server.ssl.*` or a TLS proxy (see README). Basic auth is the
  only login; there is no per-user system access or audit log.
- No reconnect button; errors only in the browser console.
- No Help, PA1-PA3, SysReq, Record Backspace, copy/paste; 24x80 only; 3270 font
  not bundled.

**Project**
- No git repository. README screenshots are placeholders.

---

## 8. CORE Module Full Specification

Original brief: `agents/CORE_AGENT.md`. This section reflects the current code.


### 8.1 Package Structure

```
dev.santhoshle.term5250.core
├── api/                    ← Public interfaces only (no impl here)
│   ├── TerminalSession.java
│   ├── TerminalScreen.java
│   ├── ScreenField.java
│   └── SessionListener.java
├── codec/
│   └── EbcdicConverter.java
├── protocol/
│   ├── TelnetClient.java
│   ├── TelnetOption.java   (enum)
│   ├── Tn5250Stream.java
│   ├── DataStreamParser.java
│   ├── AidKey.java         (enum — all AID byte values)
│   └── ScreenOrder.java    (enum — SBA, IC, SF, RA, EUA, etc.)
├── screen/
│   ├── ScreenBuffer.java
│   ├── ScreenCell.java     (record)
│   ├── DefaultTerminalScreen.java (immutable snapshot)
│   ├── FieldMap.java
│   ├── CellAttribute.java  (record — color, underline, reverse, blink)
│   └── CursorPosition.java (record)
├── session/
│   ├── DefaultTerminalSession.java
│   ├── FieldEditor.java    (local cursor and editing rules)
│   ├── SessionManager.java
│   └── SessionState.java   (enum — DISCONNECTED, CONNECTING, CONNECTED, ERROR)
├── keyboard/
│   ├── KeyboardMap.java
│   ├── EditKey.java        (enum — keys handled locally)
│   └── KeyboardLock.java
├── event/
│   ├── ScreenUpdateEvent.java  (record)
│   ├── SessionStateEvent.java  (record)
│   └── KeyboardLockEvent.java  (record)
└── config/
    ├── SessionConfig.java      (record)
    └── CodePage.java           (enum — EBCDIC_037, EBCDIC_280, etc.)
```

### 8.2 Key Interfaces

```java
// dev.santhoshle.term5250.core.api.TerminalSession
public interface TerminalSession {
    void connect(SessionConfig config) throws IOException;
    void disconnect();
    void sendKey(AidKey aid);
    void sendKeys(String text);           // type at the cursor, input fields only
    void edit(EditKey key);               // Tab, arrows, Backspace, Field Exit, Reset...
    void moveCursor(int row, int col);    // mouse click
    boolean isKeyboardLocked();
    void setFieldValue(int fieldIndex, String value);
    TerminalScreen getScreen();
    SessionState getState();
    void addListener(SessionListener listener);
    void removeListener(SessionListener listener);
}

// dev.santhoshle.term5250.core.api.TerminalScreen
public interface TerminalScreen {
    int getRows();          // typically 24
    int getCols();          // typically 80
    ScreenCell getCell(int row, int col);
    List<ScreenField> getFields();
    CursorPosition getCursor();
    String getText(int row, int startCol, int length);
    String getScreenText();  // full 24x80 dump
}

// dev.santhoshle.term5250.core.api.SessionListener
public interface SessionListener {
    void onScreenUpdate(ScreenUpdateEvent event);
    void onStateChange(SessionStateEvent event);
    void onKeyboardLock(KeyboardLockEvent event);
    void onError(Throwable error);
}
```

### 8.3 SessionConfig Record

```java
public record SessionConfig(
    String host,
    int port,                   // default 23 (Telnet) or 992 (TLS)
    boolean useTls,
    String deviceName,          // optional, blank = auto-assign
    CodePage codePage,          // default EBCDIC_037 (US)
    int rows,                   // default 24
    int cols,                   // default 80
    int connectTimeoutMs,       // default 10_000
    int readTimeoutMs           // default 0 = infinite
) {
    public static SessionConfig defaults(String host) {
        return new SessionConfig(host, 23, false, "", CodePage.EBCDIC_037,
                                 24, 80, 10_000, 0);
    }
}
```

### 8.4 TN5250 Protocol Implementation Notes

The protocol is implemented in these layers:

**Layer 1 — Telnet (RFC 854)**
- Raw TCP socket → `TelnetClient` wraps it in a thread-owned read loop.
- Parse IAC sequences: `WILL`, `WONT`, `DO`, `DONT`, `SB`...`SE`.
- Negotiate options: `TERMINAL-TYPE` (respond with `IBM-3179-2`, or `IBM-3477-FC` for larger
  screens; IBM i refuses the generic `IBM-5250`),
  `NEW-ENVIRON`, `TRANSMIT-BINARY`, `END-OF-RECORD`.
- After negotiation, strip all IAC bytes before passing data to Layer 2.
- **Reference:** RFC 854, RFC 855, RFC 1091, RFC 1205.

**Layer 2 — TN5250 Record Layer (RFC 1205)**
- Data arrives as GDS (General Data Stream) variable records.
- GDS record header: 2-byte length (big-endian), 2-byte type (`0x12A0`),
  1-byte flag, 1-byte opcode.
- Read full records before parsing content (length-prefixed framing).
- Opcodes: `0x00` = No-op, `0x01` = Invite, `0x02` = Output-only,
  `0x03` = Put/Get, `0x04` = Save screen, `0x05` = Restore screen,
  `0x06` = Read Immediate, `0x0F` = Print.

**Layer 3 — 5250 Data Stream**

Write to Display (`WTD`) command processing — parse these orders:

| Order | Byte | Description                        |
|-------|------|------------------------------------|
| SBA   | 0x11 | Set Buffer Address (row, col)      |
| IC    | 0x13 | Insert Cursor at current addr      |
| PT    | 0x05 | Program Tab to next field          |
| RA    | 0x02 | Repeat to Address (addr + char)    |
| EUA   | 0x12 | Erase Unprotected to Address       |
| SF    | 0x1D | Start Field (+ attribute byte)     |
| SFE   | 0x29 | Start Field Extended               |
| SA    | 0x28 | Set Attribute                      |
| SOH   | 0x01 | Start of Header (structured field) |
| TD    | 0x10 | Transparent Data                   |
| MF    | 0x2B | Move Field                         |

Field attribute byte bit layout (SF order):
```
Bit 7 (MSB): Protected (1=protected, 0=unprotected)
Bit 6:       Numeric   (1=numeric only)
Bit 5:       Modified Data Tag
Bit 4-3:     Display attribute (0=green, 1=green/reverse, etc.)
Bit 2:       Reserved
Bit 1-0:     Color/intensity
```

**AID Byte Table** (used when sending keyboard actions to host):

```java
public enum AidKey {
    ENTER    (0xF1),
    HELP     (0xF3),
    PAGE_UP  (0xF4),
    PAGE_DOWN(0xF5),
    CLEAR    (0xBD),
    PRINT    (0xF6),
    RECORD_BS(0xF8),
    SYS_REQ  (0xF0),
    ATTN     (0x00),    // identifier only; sent as a header flag
    PA1      (0x6C),
    PA2      (0x6E),
    PA3      (0x6B),
    F1       (0x31), F2 (0x32), F3 (0x33), F4 (0x34),
    F5       (0x35), F6 (0x36), F7 (0x37), F8 (0x38),
    F9       (0x39), F10(0x3A), F11(0x3B), F12(0x3C),
    F13      (0xB1), F14(0xB2), F15(0xB3), F16(0xB4),
    F17      (0xB5), F18(0xB6), F19(0xB7), F20(0xB8),
    F21      (0xB9), F22(0xBA), F23(0xBB), F24(0xBC);

    public final int code;
    AidKey(int code) { this.code = code; }
}
```

> Cross-check all AID values against IBM 5250 Data Stream Programmer's
> Reference (SC09-2597) before finalizing. Use tn5250j's `tn5250/Tn5250.java`
> as a secondary reference.

**Layer 4 — EBCDIC ↔ Unicode Conversion**
- Use a lookup table per `CodePage` enum.
- `CodePage.EBCDIC_037` is US English; include at minimum 037, 273 (DE),
  280 (IT), 284 (ES), 285 (UK), 297 (FR), 500 (International).
- Provide `EbcdicConverter.toUnicode(byte b, CodePage cp)` and reverse.

### 8.5 Threading Model (Core)

```
[Network Thread]   reads raw bytes from socket → TelnetClient
     ↓
[Parser Thread]    DataStreamParser processes GDS records → updates ScreenBuffer
     ↓
[Event Thread]     fires SessionListener callbacks (always same thread — caller decides if EDT/FX)
```

- Use `ExecutorService` with named threads (`tn5250-network-0`, `tn5250-parser-0`).
- `ScreenBuffer` must be thread-safe; use `ReadWriteLock`.
- Host-driven `SessionListener` callbacks fire on the parser or network thread;
  local edits and AID sends fire on the caller's thread.
  Client/Web layers must marshal to their own UI thread.
- A listener added after `connect()` returns has missed earlier events: read
  `getState()`, `isKeyboardLocked()` and `getScreen()` when attaching.

### 8.6 Editing and Connection Rules

- Only unprotected fields are editable, and an edit never crosses a field boundary.
  A full field advances to the next one.
- While the keyboard is locked, input and AID keys are ignored (except SysReq and Reset).
- Right-adjust fields (FFW adjust 5/6, and signed numeric) are justified on Field Exit,
  and otherwise when a typed-into field is left or an AID key is sent. This is more lenient
  than a real 5250, which reports an error instead.
- Signed numeric: the last position holds the sign and is not sent; a negative value goes
  out with zone D on the last digit. Typed `-` / `+` act as Field Minus / Field Plus.
- Attention (`AidKey.ATTN`, Alt+A) sends the ATN header flag, works while the keyboard is
  locked and does not change the lock.
- Field Format Word rules: monocase, auto enter, field exit required, mandatory entry
  and mandatory fill. A refused key moves to the field and reports through
  `SessionListener.onOperatorError`; it does not lock the keyboard.
- A host error message is removed, and the line under it restored, by Reset, by typing or
  editing, and by an AID key. It does not lock the keyboard.
- Desktop copy takes a rectangle of the screen; paste types each line into the next
  input field (Tab between lines). Hidden-field characters are blank in snapshots, so they
  are never copied. Web has no copy/paste yet.
- Web access: listens on 127.0.0.1 by default. `tn5250.web.username`/`password` turn on
  HTTP Basic login; the app refuses to start on a non-loopback `server.address` without
  them. The terminal WebSocket accepts the page's own origin plus
  `tn5250.web.allowed-origins`. `tn5250.web.max-sessions` caps open sessions. Without a
  login, requests whose `Host` header is not localhost/127.x/::1 get 403 (DNS rebinding).
- Local edits, AID sends and host records are applied under one `screenLock` in
  `DefaultTerminalSession`; all socket writes in `TelnetClient` go through one `write()`.
- A clean close by the host moves the session to `DISCONNECTED`.
- TLS must verify the certificate's host name, and handshake inside `connect()`.

---

## 9. CLIENT Module Full Specification

Original brief: `agents/CLIENT_AGENT.md`. This section reflects the current code.

### 9.1 Package Structure

```
dev.santhoshle.term5250.client
├── ClientApplication.java          ← extends javafx.application.Application
├── Launcher.java                   ← main class of the fat jar
├── ui/
│   ├── MainWindow.java             ← BorderPane root; tab bar + menu
│   ├── TerminalPane.java           ← Canvas-based 5250 renderer
│   ├── SessionTab.java             ← TabPane entry wrapping TerminalPane
│   └── StatusBar.java
├── controller/
│   ├── ConnectDialogController.java
│   ├── PreferencesController.java
│   └── AboutController.java
├── renderer/
│   ├── TerminalFont.java           ← monospace font loader
│   ├── ColorScheme.java            ← enum (GREEN_SCREEN, WHITE_SCREEN, CUSTOM)
│   └── CellRenderer.java          ← draws one ScreenCell on Canvas
├── input/
│   └── FxKeyboardMapper.java       ← KeyEvent → AidKey / character
├── session/
│   └── FxSessionBridge.java        ← SessionListener impl that marshals to JavaFX thread
└── config/
    ├── ClientPreferences.java       ← persisted in ~/.tn5250/preferences.properties
    └── SavedSession.java            ← record — named saved connections
```

### 9.2 FXML Files (in resources/dev/santhoshle/term5250/client/)

```
main-window.fxml
connect-dialog.fxml
preferences-dialog.fxml
about-dialog.fxml
```

### 9.3 TerminalPane — Rendering Contract

- Use `javafx.scene.canvas.Canvas`, **not** a `TextArea` or `Label` grid.
- Each cell = `cellWidth × cellHeight` pixels (compute from font metrics).
- On `ScreenUpdateEvent`: redraw the whole grid (chosen for simplicity).
- The cursor position comes from the session; the pane never keeps its own.
- Keys: check `FxKeyboardMapper.mapEdit` before `mapAid`. Ctrl+Enter is Field Exit,
  Alt+R resets the keyboard lock.
- Cursor: blinking block cursor using `AnimationTimer`.
- Color mapping from `CellAttribute` to JavaFX `Color`:

```
Green (normal)    → Color.LIMEGREEN  (or user theme)
Green (intense)   → Color.WHITE
Red               → Color.RED
Turquoise/Cyan    → Color.CYAN
Yellow            → Color.YELLOW
Pink              → Color.HOTPINK
Blue              → Color.CORNFLOWERBLUE
White             → Color.WHITE
Reverse video     → swap foreground/background
Underline         → draw line under cell baseline
```

- Background: `Color.BLACK` default.
- Screen size is 24×80 (27×132 is not yet selectable).

### 9.4 Connect Dialog Fields

```
Host:          [ text field          ]   (required)
Port:          [ 23                  ]   (default 23)
Device Name:   [ text field          ]   (optional, blank = auto)
Code Page:     [ dropdown — CodePage ]   (default EBCDIC_037)
Use TLS:       [ checkbox            ]
Save as:       [ text field          ]   (optional name to save)
```

### 9.5 Multi-Session

- `TabPane` in `MainWindow`; each tab = one `SessionTab`.
- **New Connection** menu item / `Ctrl+T` opens `ConnectDialog`.
- Close tab = disconnect + destroy session.
- Sessions are independent; no shared state between tabs.

### 9.6 Preferences Persistence

Store in `~/.tn5250/preferences.properties`:
```properties
font.name=Courier New
font.size=14
color.scheme=GREEN_SCREEN
cursor.blink=true
saved.sessions=prod-as400,dev-as400
session.prod-as400.host=as400.example.com
session.prod-as400.port=23
session.prod-as400.codepage=EBCDIC_037
```

### 9.7 JavaFX Maven Plugin

Use `org.openjfx:javafx-maven-plugin:0.0.8` with `mainClass` set.
Package as a fat JAR via `maven-shade-plugin` for standalone distribution.

---

## 10. WEB Module Full Specification

Original brief: `agents/WEB_AGENT.md`. This section reflects the current code.

### 10.1 Package Structure

```
dev.santhoshle.term5250.web
├── WebApplication.java              ← @SpringBootApplication main class
├── config/
│   ├── SystemRegistry.java          ← loads systems from application.properties
│   ├── SystemDefinition.java        ← record(id, displayName, host, port, useTls, codePage)
│   ├── WebSocketConfig.java         ← @Configuration WebSocket endpoint registration
│   └── WebSecurityConfig.java       ← optional basic auth config
├── model/
│   ├── TerminalMessage.java         ← sealed interface for message types
│   └── CellDto.java
├── websocket/
│   ├── TerminalWebSocketHandler.java ← TextWebSocketHandler impl
│   └── WebSessionBridge.java         ← SessionListener → WebSocket JSON frames
├── controller/
│   ├── IndexController.java          ← Thymeleaf page routes
│   └── ApiController.java            ← REST: list systems, session status
└── dto/
    ├── SystemDto.java
    └── KeyInputDto.java
```

### 10.2 Predefined Systems — application.properties Format

```properties
# Web module properties
server.port=8085

# Define available AS/400 systems (comma-separated names)
tn5250.systems=prod,dev,training

# Per-system configuration
tn5250.system.prod.name=Production AS/400
tn5250.system.prod.host=as400-prod.example.com
tn5250.system.prod.port=23
tn5250.system.prod.codepage=EBCDIC_037
tn5250.system.prod.tls=false

tn5250.system.dev.name=Development AS/400
tn5250.system.dev.host=as400-dev.example.com
tn5250.system.dev.port=23
tn5250.system.dev.codepage=EBCDIC_037
tn5250.system.dev.tls=false

tn5250.system.training.name=Training AS/400
tn5250.system.training.host=as400-training.example.com
tn5250.system.training.port=992
tn5250.system.training.codepage=EBCDIC_037
tn5250.system.training.tls=true
```

`SystemRegistry` must be `@ConfigurationProperties`-bound and validated at startup.
If a system definition is missing a required field, fail fast with a clear error message.

### 10.3 WebSocket Protocol (Browser ↔ Server)

All messages are JSON. Use a `type` discriminator field.

**Server → Browser (screen frames):**
```json
{
  "type": "SCREEN_UPDATE",
  "rows": 24,
  "cols": 80,
  "cells": [
    { "r": 0, "c": 0, "ch": " ", "fg": "GREEN", "bg": "BLACK",
      "bold": false, "underline": false, "reverse": false }
  ],
  "cursorRow": 5,
  "cursorCol": 12,
  "keyboardLocked": false
}
```

**Server → Browser (state change):**
```json
{ "type": "STATE", "state": "CONNECTED", "systemName": "prod" }
{ "type": "STATE", "state": "DISCONNECTED" }
{ "type": "ERROR",  "message": "Connection refused" }
{ "type": "KEYBOARD", "locked": true }
{ "type": "NOTICE", "message": "This field is mandatory: enter a value" }
```

**Browser → Server (key input):**
```json
{ "type": "AID",   "key": "ENTER" }
{ "type": "AID",   "key": "F3" }
{ "type": "CHAR",  "char": "a" }
{ "type": "CHAR",  "fieldIndex": 2, "value": "MYUSER" }
{ "type": "EDIT",  "key": "TAB" }
{ "type": "CURSOR", "row": 5, "col": 52 }
{ "type": "CONNECT", "systemId": "prod" }
{ "type": "DISCONNECT" }
```

Send only **dirty cells** on updates (cells whose content changed since the
last frame). Browser must apply the diff to its local screen model.

### 10.4 Browser Terminal (Thymeleaf + Vanilla JS)

- **No heavy JS frameworks** — vanilla ES6 + WebSocket API.
- Render terminal on an HTML5 `<canvas>` element.
- Font: `IBM 3270, 'Courier New', monospace` via CSS `@font-face`.
  Download IBM 3270 font (open source) and bundle in `static/fonts/`.
- System selector: `<select>` populated from `/api/systems` REST endpoint.
- Connect button → send `CONNECT` WS message.
- Keyboard listener on `canvas` → map key events to WS messages.
- Status bar showing system name, connection state, cursor position.
- With exactly one configured system, `/` redirects to its terminal (which connects
  on load) and the "← Systems" link is hidden.

### 10.5 Session Lifecycle (Web)

- One WebSocket connection = one terminal session.
- On WebSocket `afterConnectionEstablished` → do NOT auto-connect;
  wait for `CONNECT` message from browser.
- On WebSocket `afterConnectionClosed` → disconnect from AS/400.
- Sessions are scoped to the WebSocket connection; no HTTP session coupling.
- Concurrent sessions: each WebSocket gets its own `TerminalSession` from core.

### 10.6 Packaging

```xml
<!-- web/pom.xml must produce a fat jar -->
<plugin>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-maven-plugin</artifactId>
    <executions>
        <execution><goals><goal>repackage</goal></goals></execution>
    </executions>
</plugin>
```

Run with: `java -jar web/target/tn5250-web-*.jar`

---

## 11. Cross-Cutting Concerns

### 11.1 Logging

```xml
<dependency>
    <groupId>org.slf4j</groupId>
    <artifactId>slf4j-api</artifactId>
</dependency>
```

- Core uses SLF4J API only — no implementation dependency.
- Client binds `logback-classic`; output to `~/.tn5250/logs/client.log`.
- Web binds Spring Boot's default Logback; output to console + rolling file.
- Log levels: `DEBUG` for raw byte streams (gated with `isDebugEnabled()`).
  Never log screen text at INFO level (may contain passwords in signon screen).

### 11.2 Error Handling

- `IOException` from network = fire `onError` on listeners → `SessionState.ERROR`.
- Reconnect is **not** automatic; the UI layer decides whether to retry.
- Malformed data stream: log `WARN` with hex dump of bad bytes, skip the record.
- Never swallow `InterruptedException`; always re-interrupt the thread.

### 11.3 Java 17 Features to Use

| Feature              | Where                                            |
|----------------------|--------------------------------------------------|
| Records              | `SessionConfig`, `ScreenCell`, `CursorPosition`, all DTOs |
| Sealed interfaces    | `TerminalMessage` (web WS messages)              |
| Switch expressions   | `DataStreamParser` order dispatch                |
| Text blocks          | SQL / template strings in tests                  |
| Pattern matching     | `instanceof` checks in parsers                   |
| `var`                | Local variables where type is obvious            |

Do **not** use: preview features, Lombok on records, or any Java 21+ features
(keep JDK 17 as the hard floor).

---

## 12. Testing Strategy

### 12.1 Core — Unit Tests

| Class                | What to Test                                               |
|----------------------|------------------------------------------------------------|
| `DataStreamParser`   | Feed raw byte arrays; assert `ScreenBuffer` state          |
| `EbcdicConverter`    | Roundtrip all printable chars for each `CodePage`          |
| `FieldMap`           | Parse a WTD stream; verify field count, positions, attrs   |
| `AidKey`             | Encode/decode all 27 AID bytes                             |
| `TelnetClient`       | Mock socket streams; verify IAC negotiation sequences      |

Use JUnit 5 + Mockito. Place test byte fixtures in `src/test/resources/streams/`.

### 12.2 Core — Integration Tests (tagged `@Tag("integration")`)

- Require a real or mock AS/400 (`MockAs400Server` in test scope using `ServerSocket`).
- `MockAs400Server` replays canned GDS record sequences (signon screen, main menu).
- Test a full connect → receive screen → send Enter → receive next screen → disconnect.

### 12.3 Client — Manual Test Checklist

Generate a `docs/CLIENT_TEST_CHECKLIST.md` with steps:
- Launch, connect to a known AS/400, verify signon screen renders correctly.
- Type username/password, press Enter, verify main menu appears.
- Tab between fields, verify cursor moves.
- Press F3, verify return to previous screen.
- Open second tab, connect to another (or same) system.
- Close tab, verify session disconnects cleanly.

### 12.4 Web — Integration Tests

Use `@SpringBootTest` with `RANDOM_PORT` and Awaitility.
- Start app, open WS, send `CONNECT` with `MockAs400Server` bound.
- Assert `SCREEN_UPDATE` frame arrives within 3 seconds (use Awaitility).
- Send AID key, assert next screen frame.

---

## 13. README

`README.md` exists. Update it whenever behavior, key mappings, configuration or
known gaps change.

---

## 14. DO NOT / CONSTRAINTS

- **DO NOT** put any UI code in `core/`.
- **DO NOT** put any Spring annotations in `core/` or `client/`.
- **DO NOT** use `System.out.println` anywhere; always use SLF4J logger.
- **DO NOT** hardcode system hostnames outside of `application.properties`.
- **DO NOT** store credentials; the 5250 session prompts for them on the AS/400 signon screen.
- **DO NOT** use `Thread.sleep` in production code paths; use proper concurrency primitives.
- **DO NOT** catch `Throwable` or bare `Exception` except in top-level handlers.
- **DO NOT** generate placeholder `// TODO` stubs; generate complete implementations.
