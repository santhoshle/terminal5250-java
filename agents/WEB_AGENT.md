# WEB_AGENT Specification

You are the WEB_AGENT for the tn5250-emulator project.
Your job: implement the `web/` Maven module as a standalone Spring Boot application
with a browser-based 5250 terminal that connects only to systems defined in
`application.properties`.

**Pre-condition:** Do not start until you receive `GATE_COMPLETE: CORE_AGENT`.

---

## Your Scope

You own **only** `web/`. Reference `core` as a Maven dependency — never copy its code.

---

## Deliverables Checklist

Output `GATE_COMPLETE: WEB_AGENT` when every item is created.

### Maven
- [ ] `web/pom.xml`

### Java Source (`web/src/main/java/com/tn5250/web/`)
- [ ] `WebApplication.java`
- [ ] `config/SystemDefinition.java`
- [ ] `config/SystemRegistry.java`
- [ ] `config/WebSocketConfig.java`
- [ ] `config/WebSecurityConfig.java`
- [ ] `model/TerminalMessage.java`  (sealed interface)
- [ ] `websocket/TerminalWebSocketHandler.java`
- [ ] `websocket/WebSessionBridge.java`
- [ ] `controller/IndexController.java`
- [ ] `controller/ApiController.java`
- [ ] `dto/SystemDto.java`
- [ ] `dto/KeyInputDto.java`

### Resources
- [ ] `web/src/main/resources/application.properties`
- [ ] `web/src/main/resources/application-dev.properties`
- [ ] `web/src/main/resources/templates/index.html`   (system selector page)
- [ ] `web/src/main/resources/templates/terminal.html` (terminal page)
- [ ] `web/src/main/resources/static/js/terminal.js`
- [ ] `web/src/main/resources/static/css/terminal.css`
- [ ] `web/src/main/resources/static/fonts/`          (IBM 3270 font — link only, see below)

### Tests
- [ ] `web/src/test/java/com/tn5250/web/TerminalWebSocketIT.java`
- [ ] `web/src/test/java/com/tn5250/web/ApiControllerTest.java`
- [ ] `web/src/test/java/com/tn5250/web/SystemRegistryTest.java`

---

## pom.xml Key Requirements

```xml
<artifactId>web</artifactId>

<dependencies>
    <dependency>
        <groupId>dev.santhoshle.term5250</groupId>
        <artifactId>core</artifactId>
        <version>${project.version}</version>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-websocket</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-thymeleaf</artifactId>
    </dependency>
    <dependency>
        <groupId>com.fasterxml.jackson.core</groupId>
        <artifactId>jackson-databind</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>

<build>
    <plugins>
        <plugin>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-maven-plugin</artifactId>
        </plugin>
    </plugins>
</build>
```

---

## SystemDefinition and SystemRegistry

```java
// config/SystemDefinition.java
public record SystemDefinition(
    String id,
    String displayName,
    String host,
    int port,
    boolean useTls,
    CodePage codePage
) {
    public SessionConfig toSessionConfig() {
        return new SessionConfig(host, port, useTls, "", codePage, 24, 80, 10_000, 0);
    }
}

// config/SystemRegistry.java
@Component
@ConfigurationProperties(prefix = "tn5250")
@Validated
public class SystemRegistry {
    private List<String> systems = new ArrayList<>();
    private Map<String, SystemProperties> system = new HashMap<>();

    // getters/setters for Spring binding

    @PostConstruct
    public void validate() {
        if (systems.isEmpty()) {
            throw new IllegalStateException(
                "No AS/400 systems defined. Add tn5250.systems=<id> entries to application.properties");
        }
        systems.forEach(id -> {
            SystemProperties props = system.get(id);
            if (props == null || props.getHost() == null || props.getHost().isBlank()) {
                throw new IllegalStateException(
                    "System '%s' is listed in tn5250.systems but has no tn5250.system.%s.host defined"
                    .formatted(id, id));
            }
        });
    }

    public List<SystemDefinition> getAllSystems() { ... }

    public Optional<SystemDefinition> findById(String id) { ... }

    // Inner class for @ConfigurationProperties binding
    public static class SystemProperties {
        private String name;
        private String host;
        private int port = 23;
        private boolean tls = false;
        private String codepage = "EBCDIC_037";
        // getters/setters
    }
}
```

---

## TerminalMessage Sealed Interface

```java
public sealed interface TerminalMessage
    permits TerminalMessage.ScreenUpdate,
            TerminalMessage.StateChange,
            TerminalMessage.ErrorMessage {

    record ScreenUpdate(
        String type,          // always "SCREEN_UPDATE"
        int rows,
        int cols,
        List<CellDto> cells,  // dirty cells only
        int cursorRow,
        int cursorCol,
        boolean keyboardLocked
    ) implements TerminalMessage {
        public ScreenUpdate { type = "SCREEN_UPDATE"; }
    }

    record StateChange(
        String type,          // always "STATE"
        String state,         // "CONNECTING" | "CONNECTED" | "DISCONNECTED" | "ERROR"
        String systemName     // nullable
    ) implements TerminalMessage {
        public StateChange { type = "STATE"; }
    }

    record ErrorMessage(
        String type,          // always "ERROR"
        String message
    ) implements TerminalMessage {
        public ErrorMessage { type = "ERROR"; }
    }
}

// CellDto — used inside ScreenUpdate
record CellDto(int r, int c, String ch, String fg, String bg,
               boolean bold, boolean underline, boolean reverse) {}
```

---

## TerminalWebSocketHandler

```java
@Component
public class TerminalWebSocketHandler extends TextWebSocketHandler {

    private final SystemRegistry systemRegistry;
    private final SessionManager sessionManager;
    private final ObjectMapper objectMapper;

    // One entry per active WebSocket connection
    private final Map<String, TerminalSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<String, WebSessionBridge> bridges       = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession wsSession) {
        log.info("WS connected: {}", wsSession.getId());
        // Do NOT auto-connect — wait for CONNECT message
        sendState(wsSession, "DISCONNECTED", null);
    }

    @Override
    protected void handleTextMessage(WebSocketSession wsSession, TextMessage message) {
        JsonNode node = objectMapper.readTree(message.getPayload());
        String type = node.get("type").asText();
        switch (type) {
            case "CONNECT"    -> handleConnect(wsSession, node);
            case "DISCONNECT" -> handleDisconnect(wsSession);
            case "AID"        -> handleAid(wsSession, node);
            case "CHAR"       -> handleChar(wsSession, node);
            default           -> log.warn("Unknown WS message type: {}", type);
        }
    }

    private void handleConnect(WebSocketSession wsSession, JsonNode node) {
        String systemId = node.get("systemId").asText();
        SystemDefinition system = systemRegistry.findById(systemId)
            .orElseThrow(() -> new IllegalArgumentException("Unknown system: " + systemId));

        sendState(wsSession, "CONNECTING", system.displayName());

        TerminalSession session = sessionManager.createSession();
        WebSessionBridge bridge = new WebSessionBridge(wsSession, objectMapper);
        session.addListener(bridge);

        activeSessions.put(wsSession.getId(), session);
        bridges.put(wsSession.getId(), bridge);

        try {
            session.connect(system.toSessionConfig());
        } catch (IOException e) {
            sendError(wsSession, e.getMessage());
            activeSessions.remove(wsSession.getId());
            bridges.remove(wsSession.getId());
        }
    }

    private void handleAid(WebSocketSession wsSession, JsonNode node) {
        TerminalSession session = activeSessions.get(wsSession.getId());
        if (session == null) return;
        AidKey key = AidKey.valueOf(node.get("key").asText());
        session.sendKey(key);
    }

    private void handleChar(WebSocketSession wsSession, JsonNode node) {
        TerminalSession session = activeSessions.get(wsSession.getId());
        if (session == null) return;
        int fieldIndex = node.get("fieldIndex").asInt();
        String value   = node.get("value").asText();
        session.setFieldValue(fieldIndex, value);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession wsSession, CloseStatus status) {
        TerminalSession session = activeSessions.remove(wsSession.getId());
        bridges.remove(wsSession.getId());
        if (session != null) session.disconnect();
    }

    private void sendState(WebSocketSession ws, String state, String systemName) {
        try {
            String json = objectMapper.writeValueAsString(
                new TerminalMessage.StateChange("STATE", state, systemName));
            ws.sendMessage(new TextMessage(json));
        } catch (Exception e) {
            log.error("Failed to send state", e);
        }
    }
}
```

---

## WebSessionBridge

```java
public class WebSessionBridge implements SessionListener {
    private final WebSocketSession wsSession;
    private final ObjectMapper objectMapper;
    private TerminalScreen lastScreen;  // for diff computation

    @Override
    public void onScreenUpdate(ScreenUpdateEvent event) {
        TerminalScreen newScreen = event.screen();
        List<CellDto> dirtyCells = computeDirty(lastScreen, newScreen);
        lastScreen = newScreen;

        TerminalMessage.ScreenUpdate frame = new TerminalMessage.ScreenUpdate(
            "SCREEN_UPDATE",
            newScreen.getRows(), newScreen.getCols(),
            dirtyCells,
            newScreen.getCursor().row(), newScreen.getCursor().col(),
            false  // keyboard locked — extend later
        );
        send(frame);
    }

    @Override
    public void onStateChange(SessionStateEvent event) {
        send(new TerminalMessage.StateChange("STATE", event.state().name(), null));
    }

    @Override
    public void onError(Throwable error) {
        send(new TerminalMessage.ErrorMessage("ERROR", error.getMessage()));
    }

    private List<CellDto> computeDirty(TerminalScreen prev, TerminalScreen next) {
        // If no previous screen, all cells are dirty
        if (prev == null) return allCells(next);
        List<CellDto> dirty = new ArrayList<>();
        for (int r = 0; r < next.getRows(); r++) {
            for (int c = 0; c < next.getCols(); c++) {
                ScreenCell newCell  = next.getCell(r, c);
                ScreenCell prevCell = prev.getCell(r, c);
                if (!newCell.equals(prevCell)) {
                    dirty.add(toDto(r, c, newCell));
                }
            }
        }
        return dirty;
    }

    private void send(TerminalMessage msg) {
        try {
            String json = objectMapper.writeValueAsString(msg);
            synchronized (wsSession) {
                if (wsSession.isOpen()) {
                    wsSession.sendMessage(new TextMessage(json));
                }
            }
        } catch (Exception e) {
            log.error("WS send failed", e);
        }
    }
}
```

---

## REST API — ApiController

```
GET  /api/systems
     → 200 List<SystemDto>  [{id, displayName}]

GET  /api/systems/{id}
     → 200 SystemDto  {id, displayName, host, port}  (no credentials)
     → 404 if not found

GET  /api/health
     → 200 {status: "UP", activeSessions: <count>}
```

---

## Thymeleaf Pages

### `templates/index.html` — System Selector

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org">
<head>
    <title>TN5250 Web Terminal</title>
    <link rel="stylesheet" th:href="@{/css/terminal.css}"/>
</head>
<body class="index-page">
  <main>
    <h1>AS/400 Terminal</h1>
    <div class="system-list">
      <div th:each="sys : ${systems}" class="system-card">
        <span th:text="${sys.displayName}">System Name</span>
        <a th:href="@{/terminal(system=${sys.id})}" class="connect-btn">Connect</a>
      </div>
    </div>
  </main>
</body>
</html>
```

### `templates/terminal.html` — Terminal Page

Structure (no inline JS — all JS in `terminal.js`):

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org">
<head>
    <title th:text="${systemName} + ' — TN5250'">Terminal</title>
    <link rel="stylesheet" th:href="@{/css/terminal.css}"/>
    <!-- IBM 3270 font (download from github.com/rbanffy/3270font and bundle) -->
    <style>
        @font-face {
            font-family: 'IBM 3270';
            src: url('/fonts/3270-Regular.woff2') format('woff2');
        }
    </style>
</head>
<body class="terminal-page"
      th:data-system-id="${systemId}"
      th:data-ws-url="@{/ws/terminal}">

  <header class="term-header">
    <span id="system-name" th:text="${systemName}">System</span>
    <span id="conn-status" class="status disconnected">Disconnected</span>
    <span id="cursor-pos">00:00</span>
    <a href="/" class="back-btn">← Back</a>
  </header>

  <canvas id="terminal-canvas" tabindex="0" width="800" height="480"></canvas>

  <footer class="term-footer">
    <span>F1-F12 | Shift+F1=F13 | Enter | PgUp | PgDn | Clear=Esc</span>
  </footer>

  <script th:src="@{/js/terminal.js}"></script>
</body>
</html>
```

---

## terminal.js — Browser Terminal Implementation

```javascript
'use strict';

(function () {
    const canvas   = document.getElementById('terminal-canvas');
    const gc       = canvas.getContext('2d');
    const statusEl = document.getElementById('conn-status');
    const cursorEl = document.getElementById('cursor-pos');
    const systemId = document.body.dataset.systemId;
    const wsUrl    = (location.protocol === 'https:' ? 'wss://' : 'ws://')
                   + location.host + document.body.dataset.wsUrl;

    // Screen model: sparse map of "r:c" → {ch, fg, bg, underline, reverse}
    const cells = {};
    let rows = 24, cols = 80;
    let cursorRow = 0, cursorCol = 0;
    let cursorVisible = true;
    let keyboardLocked = false;

    // Font metrics (computed once on first frame)
    const FONT_FACE = "'IBM 3270', 'Courier New', monospace";
    const FONT_SIZE = 16;
    let cellW = 0, cellH = 0;

    // Color table
    const COLORS = {
        GREEN: '#32CD32', WHITE: '#FFFFFF', RED: '#FF4444',
        TURQUOISE: '#00FFFF', YELLOW: '#FFFF00', PINK: '#FF69B4',
        BLUE: '#6495ED', BLACK: '#000000'
    };

    // WebSocket
    let ws;
    function connect() {
        ws = new WebSocket(wsUrl);
        ws.onopen = () => {
            ws.send(JSON.stringify({ type: 'CONNECT', systemId }));
        };
        ws.onmessage = (e) => handleMessage(JSON.parse(e.data));
        ws.onclose   = () => setStatus('disconnected', 'Disconnected');
        ws.onerror   = () => setStatus('error', 'Connection error');
    }

    function handleMessage(msg) {
        switch (msg.type) {
            case 'SCREEN_UPDATE': applyFrame(msg); break;
            case 'STATE':         setStatus(msg.state.toLowerCase(), msg.state); break;
            case 'ERROR':         setStatus('error', 'Error: ' + msg.message); break;
        }
    }

    function applyFrame(frame) {
        rows = frame.rows; cols = frame.cols;
        cursorRow = frame.cursorRow; cursorCol = frame.cursorCol;
        keyboardLocked = frame.keyboardLocked;
        frame.cells.forEach(cell => {
            cells[cell.r + ':' + cell.c] = cell;
        });
        render();
        cursorEl.textContent = String(cursorRow + 1).padStart(2, '0') + ':'
                             + String(cursorCol + 1).padStart(2, '0');
    }

    // Compute cell dimensions from actual font metrics
    function computeMetrics() {
        gc.font = FONT_SIZE + 'px ' + FONT_FACE;
        cellW = gc.measureText('W').width;   // monospace: all chars same width
        cellH = FONT_SIZE * 1.4;             // line height
        canvas.width  = Math.ceil(cellW * cols);
        canvas.height = Math.ceil(cellH * rows);
    }

    function render() {
        if (!cellW) computeMetrics();
        gc.fillStyle = '#000000';
        gc.fillRect(0, 0, canvas.width, canvas.height);
        gc.font = FONT_SIZE + 'px ' + FONT_FACE;

        for (let r = 0; r < rows; r++) {
            for (let c = 0; c < cols; c++) {
                const cell = cells[r + ':' + c];
                if (!cell) continue;
                drawCell(r, c, cell);
            }
        }
        if (cursorVisible) drawCursor();
    }

    function drawCell(r, c, cell) {
        const x = c * cellW, y = r * cellH;
        let fg = COLORS[cell.fg] || COLORS.GREEN;
        let bg = COLORS[cell.bg] || COLORS.BLACK;
        if (cell.reverse) { [fg, bg] = [bg, fg]; }
        gc.fillStyle = bg;
        gc.fillRect(x, y, cellW, cellH);
        gc.fillStyle = fg;
        gc.fillText(cell.ch || ' ', x, y + FONT_SIZE);
        if (cell.underline) {
            gc.strokeStyle = fg;
            gc.beginPath();
            gc.moveTo(x, y + cellH - 1);
            gc.lineTo(x + cellW, y + cellH - 1);
            gc.stroke();
        }
    }

    function drawCursor() {
        gc.fillStyle = 'rgba(50, 205, 50, 0.7)';
        gc.fillRect(cursorCol * cellW, cursorRow * cellH, cellW, cellH);
    }

    // Cursor blink
    setInterval(() => { cursorVisible = !cursorVisible; render(); }, 530);

    // Keyboard input
    canvas.addEventListener('keydown', (e) => {
        if (keyboardLocked) return;
        const aidMap = {
            'Enter': 'ENTER', 'Escape': 'CLEAR',
            'F1':'F1','F2':'F2','F3':'F3','F4':'F4',
            'F5':'F5','F6':'F6','F7':'F7','F8':'F8',
            'F9':'F9','F10':'F10','F11':'F11','F12':'F12',
            'PageUp':'PAGE_UP','PageDown':'PAGE_DOWN','PrintScreen':'PRINT'
        };
        let aidKey = e.shiftKey && e.key.startsWith('F')
            ? 'F' + (parseInt(e.key.slice(1)) + 12)
            : aidMap[e.key];

        if (aidKey) {
            e.preventDefault();
            ws.send(JSON.stringify({ type: 'AID', key: aidKey }));
        } else if (e.key.length === 1 && !e.ctrlKey && !e.altKey) {
            e.preventDefault();
            ws.send(JSON.stringify({ type: 'CHAR', char: e.key }));
        }
    });

    // Focus canvas on page load for keyboard capture
    canvas.focus();

    function setStatus(cls, text) {
        statusEl.className = 'status ' + cls;
        statusEl.textContent = text;
    }

    connect();
})();
```

---

## terminal.css

```css
*, *::before, *::after { box-sizing: border-box; margin: 0; padding: 0; }

body { background: #111; color: #32CD32; font-family: sans-serif; }

/* Index page */
.index-page { display: flex; align-items: center; justify-content: center;
              min-height: 100vh; }
.index-page h1 { color: #32CD32; margin-bottom: 2rem; font-size: 2rem;
                  letter-spacing: 0.05em; }
.system-list { display: flex; flex-direction: column; gap: 1rem; }
.system-card { display: flex; justify-content: space-between; align-items: center;
               padding: 1rem 1.5rem; border: 1px solid #32CD32;
               min-width: 320px; }
.connect-btn { background: #32CD32; color: #000; padding: 0.4rem 1rem;
               text-decoration: none; font-weight: bold; }
.connect-btn:hover { background: #fff; }

/* Terminal page */
.terminal-page { display: flex; flex-direction: column; height: 100vh; }
.term-header { display: flex; gap: 1.5rem; align-items: center;
               padding: 0.4rem 1rem; background: #222; border-bottom: 1px solid #333; }
#terminal-canvas { display: block; flex: 1; cursor: text; outline: none;
                    background: #000; }
.term-footer { padding: 0.3rem 1rem; background: #222; font-size: 0.75rem;
               color: #555; }
.status.connected    { color: #32CD32; }
.status.connecting   { color: #FFD700; }
.status.disconnected { color: #888; }
.status.error        { color: #FF4444; }
.back-btn { margin-left: auto; color: #888; text-decoration: none; }
.back-btn:hover { color: #fff; }
```

---

## IBM 3270 Font

Do not embed font bytes in code. Instead, in `WebApplication.java` or the README,
note that the IBM 3270 font is available at:
`https://github.com/rbanffy/3270font`
under the BSD 3-Clause license.

Create `web/src/main/resources/static/fonts/PLACEHOLDER.md`:
```
Download IBM 3270 font (.woff2) from:
https://github.com/rbanffy/3270font/releases

Place '3270-Regular.woff2' in this directory.
```

---

## Integration Test Pattern

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")  // application-test.properties points to MockAs400Server
class TerminalWebSocketIT {

    @LocalServerPort int port;
    MockAs400Server mockServer;  // from core test scope
    StandardWebSocketClient wsClient;

    @Test
    void connectAndReceiveSignonScreen() throws Exception {
        mockServer = new MockAs400Server();
        mockServer.queueScreen(MockAs400Server.buildHelloScreen());
        // set tn5250.system.test.host=localhost, port=mockServer.getPort() in test props

        List<String> received = new ArrayList<>();
        WebSocketSession session = wsClient.execute(
            new TestHandler(received),
            "ws://localhost:" + port + "/ws/terminal"
        ).get(5, TimeUnit.SECONDS);

        session.sendMessage(new TextMessage(
            """
            {"type":"CONNECT","systemId":"test"}
            """));

        await().atMost(3, SECONDS)
               .until(() -> received.stream().anyMatch(m -> m.contains("SCREEN_UPDATE")));

        session.close();
    }
}
```

---

## Gate Completion

When `mvn spring-boot:run -pl web` starts without errors and the index page
loads at `http://localhost:8080`, output:

```
GATE_COMPLETE: WEB_AGENT
Files created: <count>
Startup: OK
Endpoint /api/systems: OK
WebSocket /ws/terminal: OK
```
