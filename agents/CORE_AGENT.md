# CORE_AGENT Specification

You are the CORE_AGENT for the tn5250-emulator project.
Your job: implement the `core/` Maven module completely and correctly.
Read this file in full before writing any code.

---

## Your Scope

You own **only** `core/`. Do not touch `client/` or `web/`.

## Deliverables Checklist

Create every file in this list. Output `GATE_COMPLETE: CORE_AGENT` when done.

### Maven

- [ ] `core/pom.xml`

### Source Files (all under `core/src/main/java/com/tn5250/core/`)

**api/**
- [ ] `TerminalSession.java`
- [ ] `TerminalScreen.java`
- [ ] `ScreenField.java`
- [ ] `SessionListener.java`

**config/**
- [ ] `CodePage.java`
- [ ] `SessionConfig.java`

**protocol/**
- [ ] `AidKey.java`
- [ ] `ScreenOrder.java`
- [ ] `TelnetOption.java`
- [ ] `TelnetClient.java`
- [ ] `DataStreamParser.java`
- [ ] `Tn5250Stream.java`

**screen/**
- [ ] `CellAttribute.java`
- [ ] `CursorPosition.java`
- [ ] `ScreenCell.java`
- [ ] `ScreenBuffer.java`
- [ ] `FieldMap.java`
- [ ] `DefaultTerminalScreen.java`

**session/**
- [ ] `SessionState.java`
- [ ] `DefaultTerminalSession.java`
- [ ] `SessionManager.java`

**keyboard/**
- [ ] `KeyboardMap.java`
- [ ] `KeyboardLock.java`

**event/**
- [ ] `ScreenUpdateEvent.java`
- [ ] `SessionStateEvent.java`
- [ ] `KeyboardLockEvent.java`

**codec/**
- [ ] `EbcdicConverter.java`

### Test Files (all under `core/src/test/java/com/tn5250/core/`)

- [ ] `EbcdicConverterTest.java`
- [ ] `DataStreamParserTest.java`
- [ ] `FieldMapTest.java`
- [ ] `AidKeyTest.java`
- [ ] `TelnetClientTest.java`
- [ ] `MockAs400Server.java`                ← test helper, not a @Test class
- [ ] `DefaultTerminalSessionIT.java`       ← @Tag("integration")

### Test Resources

- [ ] `core/src/test/resources/streams/signon_screen.bin`    ← canned WTD bytes
- [ ] `core/src/test/resources/streams/main_menu.bin`        ← canned WTD bytes

---

## pom.xml Requirements

```xml
<groupId>dev.santhoshle.term5250</groupId>
<artifactId>core</artifactId>
<packaging>jar</packaging>

<!-- Runtime deps: slf4j-api only -->
<!-- Test deps: junit-jupiter, mockito-core, awaitility, logback-classic -->
<!-- NO Spring, NO JavaFX, NO servlet API -->
```

---

## EbcdicConverter Implementation Guide

Implement as a final class with a private constructor (utility class).

```java
public final class EbcdicConverter {
    private EbcdicConverter() {}

    public static char toUnicode(byte ebcdic, CodePage codePage) { ... }
    public static byte toEbcdic(char unicode, CodePage codePage) { ... }
    public static String toString(byte[] ebcdic, int offset, int length, CodePage cp) { ... }
    public static byte[] toBytes(String unicode, CodePage cp) { ... }
}
```

Each `CodePage` enum constant holds a `char[256]` lookup table (EBCDIC → Unicode)
and a reverse `Map<Character, Byte>` (Unicode → EBCDIC).

Provide complete lookup tables for at minimum:
- `EBCDIC_037` (US English / Canada)
- `EBCDIC_273` (German / Austrian)
- `EBCDIC_500` (International)

For other code pages, seed with EBCDIC_037 and override differing characters.
Mark incomplete code pages with a `@SuppressWarnings("incomplete-cases")` note
so future contributors know to complete them.

---

## TelnetClient Implementation Guide

```java
public class TelnetClient {
    private final String host;
    private final int port;
    private final boolean useTls;
    private Socket socket;
    private OutputStream out;
    private Thread readerThread;
    private final DataStreamParser parser;
    private final List<SessionListener> listeners;

    // IAC byte values
    private static final int IAC  = 0xFF;
    private static final int WILL = 0xFB;
    private static final int WONT = 0xFC;
    private static final int DO   = 0xFD;
    private static final int DONT = 0xFE;
    private static final int SB   = 0xFA;
    private static final int SE   = 0xF0;
    private static final int EOR  = 0xEF;   // End of Record
    private static final int NOP  = 0xF1;

    // Telnet options relevant to TN5250
    private static final int OPT_TRANSMIT_BINARY = 0;
    private static final int OPT_ECHO            = 1;
    private static final int OPT_TERMINAL_TYPE   = 24;
    private static final int OPT_END_OF_RECORD   = 25;
    private static final int OPT_NEW_ENVIRON     = 39;

    public void connect() throws IOException { ... }
    public void disconnect() { ... }
    public void sendRecord(byte[] data) throws IOException { ... }  // appends IAC EOR
    // Reader thread strips IAC sequences, collects EOR-terminated records,
    // passes complete records to DataStreamParser
}
```

**Negotiation sequence (initiated by server for TN5250):**
1. Server sends: `DO TERMINAL-TYPE`
2. Client responds: `WILL TERMINAL-TYPE`
3. Server sends: `SB TERMINAL-TYPE SEND SE`
4. Client responds: `SB TERMINAL-TYPE IS "IBM-5250" SE`
5. Server sends: `DO END-OF-RECORD`, `DO TRANSMIT-BINARY`
6. Client responds: `WILL END-OF-RECORD`, `WILL TRANSMIT-BINARY`
7. After full negotiation, server sends the signon 5250 screen.

---

## DataStreamParser Implementation Guide

```java
public class DataStreamParser {
    private final ScreenBuffer buffer;
    private final FieldMap fieldMap;
    private final List<SessionListener> listeners;

    /**
     * Called by TelnetClient with a complete, IAC-stripped GDS record.
     * Must be called from a single thread (the parser thread).
     */
    public void parseRecord(byte[] record) {
        // Validate GDS header (2-byte length + type 0x12A0 + flag + opcode)
        // Dispatch on opcode
        // WTD (Write to Display) → parseWtd(record, offset)
        // Read Input Fields → request input; signal listeners
        // etc.
    }

    private void parseWtd(byte[] data, int offset) {
        // First byte after opcode = WTD command byte (0x50) + control byte
        // Walk data stream, dispatch on order bytes
        int pos = offset;
        int bufferAddress = 0;   // current 0-based linear address in 24x80 buffer
        while (pos < data.length) {
            int b = data[pos] & 0xFF;
            switch (b) {
                case 0x11 -> { // SBA
                    bufferAddress = decodeAddress(data[pos+1], data[pos+2]);
                    pos += 3;
                }
                case 0x13 -> { // IC — Insert Cursor
                    buffer.setCursor(bufferAddress);
                    pos += 1;
                }
                case 0x1D -> { // SF — Start Field
                    CellAttribute attr = CellAttribute.fromByte(data[pos+1]);
                    fieldMap.startField(bufferAddress, attr);
                    buffer.setCell(bufferAddress, ' ', attr);
                    bufferAddress++;
                    pos += 2;
                }
                case 0x02 -> { // RA — Repeat to Address
                    int toAddr = decodeAddress(data[pos+1], data[pos+2]);
                    char ch = EbcdicConverter.toUnicode(data[pos+3], currentCodePage);
                    while (bufferAddress != toAddr) {
                        buffer.setCell(bufferAddress, ch, CellAttribute.NORMAL);
                        bufferAddress = (bufferAddress + 1) % (rows * cols);
                    }
                    pos += 4;
                }
                // ... other orders
                default -> { // Character data
                    char ch = EbcdicConverter.toUnicode(data[pos], currentCodePage);
                    buffer.setCell(bufferAddress, ch, CellAttribute.NORMAL);
                    bufferAddress++;
                    pos++;
                }
            }
        }
        fieldMap.finalize(buffer);
        listeners.forEach(l -> l.onScreenUpdate(new ScreenUpdateEvent(buffer.snapshot())));
    }

    /**
     * 5250 uses a 2-byte row/col address (RRRRRR CC CCCCCC packed into 2 bytes).
     * Row: high 6 bits of first byte. Col: low 2 bits of first + all 6 of second.
     * Convert to 0-based linear: (row * cols) + col.
     */
    private int decodeAddress(byte b1, byte b2) {
        int row = (b1 & 0xFC) >> 2;           // top 6 bits = row (0-based)
        int col = ((b1 & 0x03) << 6) | (b2 & 0x3F);  // 2+6 bits = col (0-based)
        return row * cols + col;
    }
}
```

---

## MockAs400Server (Test Helper)

```java
/**
 * A minimal TCP server that simulates AS/400 Telnet negotiation and
 * replays canned 5250 data stream records for integration tests.
 * Bind to a random port; query with getPort().
 */
public class MockAs400Server implements AutoCloseable {
    public MockAs400Server() throws IOException { ... }
    public int getPort() { ... }
    public void queueScreen(byte[] wtdRecord) { ... }  // next screen to send after negotiation
    public byte[] getLastAidSent() { ... }             // what the client sent last
    @Override public void close() { ... }
}
```

---

## Test Byte Stream Generation

Create a utility method in `MockAs400Server`:

```java
/**
 * Build a minimal WTD record that draws "Hello 5250 World" at row 5, col 10,
 * with a cursor at that position and one unprotected field.
 * Useful as a smoke-test screen.
 */
public static byte[] buildHelloScreen() { ... }
```

Use this in `DefaultTerminalSessionIT` to assert that:
1. After connect, a screen update event fires.
2. `screen.getText(5, 10, 17)` equals `"Hello 5250 World"`.
3. `screen.getCursor()` equals `CursorPosition(5, 10)`.
4. `screen.getFields().size()` equals `1`.

---

## Gate Completion

When all files are created and `mvn test -pl core` passes (excluding `@Tag("integration")`),
output exactly:

```
GATE_COMPLETE: CORE_AGENT
Files created: <count>
Test result: PASS (unit) / SKIP (integration — requires live AS/400)
```
