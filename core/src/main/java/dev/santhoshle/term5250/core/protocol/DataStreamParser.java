package dev.santhoshle.term5250.core.protocol;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.core.api.SessionListener;
import dev.santhoshle.term5250.core.codec.EbcdicConverter;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.event.KeyboardLockEvent;
import dev.santhoshle.term5250.core.event.ScreenUpdateEvent;
import dev.santhoshle.term5250.core.keyboard.KeyboardLock;
import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.FieldFormat;
import dev.santhoshle.term5250.core.screen.FieldMap;
import dev.santhoshle.term5250.core.screen.ScreenBuffer;
import dev.santhoshle.term5250.core.screen.ScreenCell;

/**
 * Consumes complete, IAC-stripped GDS records handed off by {@link TelnetClient} and
 * executes the 5250 command stream they carry (Clear Unit, Write To Display, Write Error
 * Code, Read commands, Save/Restore Screen, Write Structured Field), updating the
 * {@link ScreenBuffer}/{@link FieldMap} and firing {@link SessionListener} callbacks.
 * Must only ever be invoked from a single thread (the owning session's parser thread).
 *
 * <p>Commands that require an immediate answer from the terminal (the 5250 Query and Save
 * Screen) are answered through the supplied {@link ResponseSender}.
 */
public final class DataStreamParser {

    private static final Logger log = LoggerFactory.getLogger(DataStreamParser.class);

    /** WTD CC2 bit: unlock the keyboard and reset any pending AID. */
    private static final int CC2_UNLOCK_KEYBOARD = 0x08;
    /** AID byte the terminal uses when answering a Write Structured Field. */
    private static final int AID_INBOUND_WSF = 0x88;
    private static final int WSF_CLASS_5250 = 0xD9;
    private static final int WSF_TYPE_QUERY = 0x70;
    private static final int MAX_SAVED_SCREENS = 64;

    /** Sends a complete GDS record back to the host. */
    @FunctionalInterface
    public interface ResponseSender {
        void send(byte[] gdsRecord) throws IOException;
    }

    private record SavedScreen(ScreenCell[] cells, CursorPosition cursor, FieldMap fields) {
    }

    private final ScreenBuffer buffer;
    private final FieldMap fieldMap;
    private final CodePage codePage;
    private final KeyboardLock keyboardLock;
    private final List<SessionListener> listeners;
    private final ResponseSender responseSender;
    private final Map<Integer, SavedScreen> savedScreens = new LinkedHashMap<>(16, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, SavedScreen> eldest) {
            return size() > MAX_SAVED_SCREENS;
        }
    };

    private volatile int pendingReadCommand = Tn5250Stream.CMD_READ_MDT_FIELDS;
    private int nextSaveId;
    /** The screen before and after the error message now showing; null if there is none. */
    private ScreenCell[] beforeError;
    private ScreenCell[] withError;
    private int errorRow;

    /** Mutable position state while walking one order stream. */
    private final class Cursor {
        int address;
        CellAttribute attr = CellAttribute.fromDisplayAttribute(0x20);
        boolean insertCursorSet;
    }

    public DataStreamParser(ScreenBuffer buffer, FieldMap fieldMap, CodePage codePage,
                             KeyboardLock keyboardLock, List<SessionListener> listeners,
                             ResponseSender responseSender) {
        this.buffer = buffer;
        this.fieldMap = fieldMap;
        this.codePage = codePage;
        this.keyboardLock = keyboardLock;
        this.listeners = listeners;
        this.responseSender = responseSender;
        this.errorRow = buffer.getRows() - 1;
    }

    /**
     * The Read command the host most recently issued ({@link Tn5250Stream#CMD_READ_MDT_FIELDS},
     * {@link Tn5250Stream#CMD_READ_INPUT_FIELDS}, ...). It decides how the session formats
     * the field data that accompanies the next AID key.
     */
    public int getPendingReadCommand() {
        return pendingReadCommand;
    }

    /**
     * Removes the host's error message, putting back what it was written over. Cells that
     * have changed since the message was written are left alone. Safe to call from any thread.
     *
     * @return true if the screen changed
     */
    public synchronized boolean clearErrorMessage() {
        if (beforeError == null) {
            return false;
        }
        ScreenCell[] cells = buffer.copyCells();
        boolean changed = false;
        for (int i = 0; i < cells.length; i++) {
            if (!beforeError[i].equals(withError[i]) && cells[i].equals(withError[i])) {
                cells[i] = beforeError[i];
                changed = true;
            }
        }
        forgetErrorMessage();
        if (changed) {
            buffer.restore(cells, buffer.getCursor());
        }
        return changed;
    }

    private synchronized void forgetErrorMessage() {
        beforeError = null;
        withError = null;
    }

    /**
     * Parses one complete GDS record. This is the parser thread's top-level processing
     * boundary: a malformed record is logged (with a hex dump at WARN) and skipped rather
     * than propagated, so a single bad record cannot bring down the parser thread.
     */
    public void parseRecord(byte[] record) {
        if (log.isDebugEnabled()) {
            log.debug("Inbound record ({} bytes): {}", record.length, hexDump(record));
        }
        try {
            Tn5250Stream.GdsHeader header = Tn5250Stream.parseHeader(record);
            if (header.type() != Tn5250Stream.GDS_TYPE) {
                log.warn("Discarding record with unexpected GDS type 0x{}: {}",
                    Integer.toHexString(header.type()), hexDump(record));
                return;
            }
            dispatch(header, record);
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            log.warn("Discarding malformed GDS record ({}): {}", e.getMessage(), hexDump(record));
        }
    }

    private void dispatch(Tn5250Stream.GdsHeader header, byte[] record) {
        switch (header.opcode()) {
            case Tn5250Stream.OPCODE_NO_OP -> log.debug("No-op record received");
            case Tn5250Stream.OPCODE_PRINT -> log.debug("Print record received (ignored)");
            case Tn5250Stream.OPCODE_CANCEL_INVITE, Tn5250Stream.OPCODE_TURN_ON_MSG_LIGHT,
                 Tn5250Stream.OPCODE_TURN_OFF_MSG_LIGHT -> log.debug("Control opcode 0x{} received",
                    Integer.toHexString(header.opcode()));
            default -> processCommands(record, header.payloadOffset());
        }
    }

    private void processCommands(byte[] data, int start) {
        boolean screenChanged = false;
        Boolean unlock = null;
        int pos = start;
        try {
            while (pos < data.length) {
                if ((data[pos] & 0xFF) != Tn5250Stream.ESC) {
                    log.warn("Expected ESC at offset {} but found 0x{}; skipping rest of record: {}",
                        pos, Integer.toHexString(data[pos] & 0xFF), hexDump(data));
                    break;
                }
                int command = data[pos + 1] & 0xFF;
                pos += 2;
                switch (command) {
                    case Tn5250Stream.CMD_CLEAR_UNIT -> {
                        clearUnit();
                        screenChanged = true;
                    }
                    case Tn5250Stream.CMD_CLEAR_UNIT_ALTERNATE -> {
                        pos += 1; // screen-size parameter; the buffer size is fixed by SessionConfig
                        clearUnit();
                        screenChanged = true;
                    }
                    case Tn5250Stream.CMD_CLEAR_FORMAT_TABLE -> fieldMap.clear();
                    case Tn5250Stream.CMD_WRITE_TO_DISPLAY -> {
                        int cc1 = data[pos] & 0xFF;
                        int cc2 = data[pos + 1] & 0xFF;
                        pos += 2;
                        if (resetsModifiedFlags(cc1)) {
                            fieldMap.resetModifiedFlags();
                        }
                        Cursor cursor = new Cursor();
                        pos = parseOrders(data, pos, cursor);
                        fieldMap.finalize(buffer);
                        if (!cursor.insertCursorSet) {
                            int home = fieldMap.firstUnprotectedAddress();
                            if (home >= 0) {
                                buffer.setCursor(home);
                            }
                        }
                        if ((cc2 & CC2_UNLOCK_KEYBOARD) != 0) {
                            unlock = Boolean.TRUE;
                        }
                        screenChanged = true;
                    }
                    case Tn5250Stream.CMD_WRITE_ERROR_CODE, Tn5250Stream.CMD_WRITE_ERROR_CODE_TO_WINDOW -> {
                        if (command == Tn5250Stream.CMD_WRITE_ERROR_CODE_TO_WINDOW) {
                            pos += 2; // window start/end columns
                        }
                        synchronized (this) {
                            clearErrorMessage(); // a second message must not hide the original line
                            CursorPosition saved = buffer.getCursor();
                            ScreenCell[] before = buffer.copyCells();
                            Cursor cursor = new Cursor();
                            cursor.address = buffer.address(errorRow, 0);
                            pos = parseOrders(data, pos, cursor);
                            if (!cursor.insertCursorSet) {
                                buffer.setCursor(saved.row(), saved.col());
                            }
                            beforeError = before;
                            withError = buffer.copyCells();
                        }
                        unlock = Boolean.TRUE;
                        screenChanged = true;
                    }
                    case Tn5250Stream.CMD_READ_INPUT_FIELDS, Tn5250Stream.CMD_READ_MDT_FIELDS,
                         Tn5250Stream.CMD_READ_MDT_FIELDS_ALT -> {
                        pos += 2; // CC1, CC2
                        pendingReadCommand = command;
                        unlock = Boolean.TRUE;
                    }
                    case Tn5250Stream.CMD_READ_IMMEDIATE, Tn5250Stream.CMD_READ_MDT_IMMEDIATE_ALT ->
                        log.warn("Read Immediate (0x{}) is not supported; host may wait for input",
                            Integer.toHexString(command));
                    case Tn5250Stream.CMD_READ_SCREEN -> sendReadScreenResponse();
                    case Tn5250Stream.CMD_SAVE_SCREEN -> sendSaveScreenResponse();
                    case Tn5250Stream.CMD_RESTORE_SCREEN -> {
                        restoreScreen(data, pos);
                        pos = data.length;
                        screenChanged = true;
                    }
                    case Tn5250Stream.CMD_ROLL -> {
                        roll(data[pos] & 0xFF, data[pos + 1] & 0xFF, data[pos + 2] & 0xFF);
                        pos += 3;
                        screenChanged = true;
                    }
                    case Tn5250Stream.CMD_WRITE_STRUCTURED_FIELD -> {
                        int length = ((data[pos] & 0xFF) << 8) | (data[pos + 1] & 0xFF);
                        handleStructuredField(data, pos, length);
                        pos += Math.max(length, 2);
                    }
                    default -> {
                        log.warn("Unsupported 5250 command 0x{}; skipping rest of record: {}",
                            Integer.toHexString(command), hexDump(data));
                        pos = data.length;
                    }
                }
            }
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            // Truncated or corrupt record: keep what was applied, tell the listeners, and
            // unlock so the user is not stuck behind a screen the host never finished.
            log.warn("Malformed 5250 command stream ({}): {}", e.getMessage(), hexDump(data));
            screenChanged = true;
            unlock = Boolean.TRUE;
        }

        if (unlock != null) {
            setKeyboardLocked(!unlock, "host ready for input");
        }
        if (screenChanged) {
            ScreenUpdateEvent event = new ScreenUpdateEvent(buffer.snapshot(fieldMap.getFields()));
            for (SessionListener listener : listeners) {
                listener.onScreenUpdate(event);
            }
        }
    }

    private void clearUnit() {
        forgetErrorMessage();
        buffer.clear();
        fieldMap.clear();
        errorRow = buffer.getRows() - 1;
    }

    private static boolean resetsModifiedFlags(int cc1) {
        int mode = cc1 & 0xE0;
        return mode == 0x40 || mode == 0x60 || mode == 0xA0 || mode == 0xC0 || mode == 0xE0;
    }

    /**
     * Walks the WTD order stream starting at {@code pos} until the next ESC byte (start of
     * the next command) or the end of the record. Returns the offset where it stopped.
     */
    private int parseOrders(byte[] data, int pos, Cursor cursor) {
        int size = buffer.getRows() * buffer.getCols();
        while (pos < data.length) {
            int b = data[pos] & 0xFF;
            if (b == Tn5250Stream.ESC) {
                break;
            }
            switch (b) {
                case 0x01 -> { // SOH
                    int length = data[pos + 1] & 0xFF;
                    if (length >= 4) {
                        int row = data[pos + 5] & 0xFF;
                        if (row >= 1 && row <= buffer.getRows()) {
                            errorRow = row - 1;
                        }
                    }
                    pos += 2 + length;
                }
                case 0x02 -> { // RA
                    int target = address(data[pos + 1], data[pos + 2]);
                    char ch = displayChar(data[pos + 3]);
                    fillTo(cursor, target, ch, size);
                    pos += 4;
                }
                case 0x03 -> { // EA
                    int target = address(data[pos + 1], data[pos + 2]);
                    int length = data[pos + 3] & 0xFF;
                    fillTo(cursor, target, ' ', size);
                    pos += 3 + Math.max(length, 1);
                }
                case 0x10 -> { // TD
                    int length = ((data[pos + 1] & 0xFF) << 8) | (data[pos + 2] & 0xFF);
                    int dataStart = pos + 3;
                    for (int i = 0; i < length; i++) {
                        putChar(cursor, displayChar(data[dataStart + i]), size);
                    }
                    pos = dataStart + length;
                }
                case 0x11 -> { // SBA
                    cursor.address = address(data[pos + 1], data[pos + 2]);
                    pos += 3;
                }
                case 0x12 -> pos += 3; // WEA: extended attributes are not modeled
                case 0x13 -> { // IC
                    buffer.setCursor(address(data[pos + 1], data[pos + 2]));
                    cursor.insertCursorSet = true;
                    pos += 3;
                }
                case 0x14 -> { // MC
                    buffer.setCursor(address(data[pos + 1], data[pos + 2]));
                    cursor.insertCursorSet = true;
                    pos += 3;
                }
                case 0x15 -> { // WDSF: windows, menus, scroll bars are not modeled
                    int length = ((data[pos + 1] & 0xFF) << 8) | (data[pos + 2] & 0xFF);
                    log.debug("Skipping WDSF structured field ({} bytes)", length);
                    pos += 1 + Math.max(length, 2);
                }
                case 0x1D -> pos = startField(data, pos + 1, cursor, size);
                default -> {
                    if (b >= 0x20 && b <= 0x3F) {
                        cursor.attr = CellAttribute.fromDisplayAttribute(b);
                        // The attribute's own position shows as a plain blank, never reverse or
                        // underlined, as on a real display.
                        buffer.setCell(cursor.address, ' ', CellAttribute.NORMAL);
                        cursor.address = (cursor.address + 1) % size;
                    } else {
                        putChar(cursor, displayChar(data[pos]), size);
                    }
                    pos += 1;
                }
            }
        }
        return pos;
    }

    /**
     * Start Field: an optional 2-byte Field Format Word (first byte 01xxxxxx) marks an input
     * field, followed by any number of 2-byte Field Control Words (first byte 100xxxxx), the
     * screen attribute byte, and the 2-byte field length. The attribute occupies the current
     * address and the field data begins at the next one.
     */
    private int startField(byte[] data, int pos, Cursor cursor, int size) {
        boolean input = false;
        int ffw1 = 0;
        int ffw2 = 0;
        if ((data[pos] & 0xC0) == 0x40) {
            input = true;
            ffw1 = data[pos] & 0xFF;
            ffw2 = data[pos + 1] & 0xFF;
            pos += 2;
        }
        while ((data[pos] & 0xE0) == 0x80) {
            pos += 2;
        }
        int attributeByte = data[pos] & 0xFF;
        int length = ((data[pos + 1] & 0xFF) << 8) | (data[pos + 2] & 0xFF);
        pos += 3;

        CellAttribute attr = CellAttribute.fromDisplayAttribute(attributeByte);
        int attrAddress = cursor.address;
        // The attribute byte's own position is displayed as a plain blank. Giving it the field's
        // presentation (e.g. underline) would shift the visible field one cell to the left.
        buffer.setCell(attrAddress, ' ', CellAttribute.NORMAL);
        cursor.address = (attrAddress + 1) % size;
        cursor.attr = attr;

        if (input) {
            boolean bypass = (ffw1 & 0x20) != 0;
            boolean modified = (ffw1 & 0x08) != 0;
            FieldFormat format = FieldFormat.fromFfw(ffw1, ffw2);
            CellAttribute fieldAttr = attr.withField(bypass, format.numeric(), modified);
            fieldMap.startField(attrAddress, fieldAttr, length, format);
            // Give every cell of the field the field's attribute (underline, nondisplay...)
            // while keeping whatever characters are already there.
            int address = cursor.address;
            for (int i = 0; i < length; i++) {
                ScreenCell existing = buffer.getCell(address / buffer.getCols(), address % buffer.getCols());
                buffer.setCell(address, existing.character(), fieldAttr);
                address = (address + 1) % size;
            }
            cursor.attr = fieldAttr;
        }
        return pos;
    }

    private void fillTo(Cursor cursor, int target, char ch, int size) {
        int guard = size;
        while (guard-- > 0) {
            buffer.setCell(cursor.address, ch, cursor.attr);
            boolean done = cursor.address == target;
            cursor.address = (cursor.address + 1) % size;
            if (done) {
                break;
            }
        }
    }

    private void putChar(Cursor cursor, char ch, int size) {
        buffer.setCell(cursor.address, ch, cursor.attr);
        cursor.address = (cursor.address + 1) % size;
    }

    private char displayChar(byte b) {
        int v = b & 0xFF;
        if (v < 0x40) {
            return ' ';
        }
        return EbcdicConverter.toUnicode(b, codePage);
    }

    /** Converts a 1-based (row, col) pair into a 0-based buffer address, clamped to the screen. */
    private int address(byte rowByte, byte colByte) {
        int row = Math.max(1, Math.min(rowByte & 0xFF, buffer.getRows()));
        int col = Math.max(1, Math.min(colByte & 0xFF, buffer.getCols()));
        return buffer.address(row - 1, col - 1);
    }

    private void roll(int control, int topRow, int bottomRow) {
        int lines = control & 0x1F;
        boolean down = (control & 0x80) != 0;
        int top = Math.max(1, topRow) - 1;
        int bottom = Math.min(buffer.getRows(), Math.max(bottomRow, topRow)) - 1;
        if (lines == 0 || top > bottom) {
            return;
        }
        int cols = buffer.getCols();
        ScreenCell blank = new ScreenCell(' ', CellAttribute.NORMAL);
        ScreenCell[] cells = buffer.copyCells();
        ScreenCell[] result = cells.clone();
        for (int row = top; row <= bottom; row++) {
            int source = down ? row - lines : row + lines;
            for (int col = 0; col < cols; col++) {
                result[row * cols + col] = source >= top && source <= bottom ? cells[source * cols + col] : blank;
            }
        }
        buffer.restore(result, buffer.getCursor());
    }

    private void handleStructuredField(byte[] data, int pos, int length) {
        if (length >= 4 && (data[pos + 2] & 0xFF) == WSF_CLASS_5250 && (data[pos + 3] & 0xFF) == WSF_TYPE_QUERY) {
            sendQueryReply();
        } else {
            log.debug("Ignoring Write Structured Field ({} bytes)", length);
        }
    }

    /**
     * Answers the 5250 Query with a fixed reply describing a 5250 emulator display station
     * (3179-2 for 24x80, 3477-FC for 27x132).
     */
    private void sendQueryReply() {
        boolean wide = buffer.getCols() > 80;
        ByteArrayOutputStream reply = new ByteArrayOutputStream();
        reply.write(0x00); // cursor row
        reply.write(0x00); // cursor column
        reply.write(AID_INBOUND_WSF);
        reply.write(0x00); // length of the query reply that follows (58 bytes)
        reply.write(0x3A);
        reply.write(WSF_CLASS_5250);
        reply.write(WSF_TYPE_QUERY);
        reply.write(0x80); // flag: query reply
        reply.write(0x06); // controller hardware class 0x0600: other WSF / 5250 emulator
        reply.write(0x00);
        reply.write(0x01); // controller code level V1R1.0
        reply.write(0x01);
        reply.write(0x00);
        reply.writeBytes(new byte[16]); // reserved
        reply.write(0x01); // device type indicator: display emulation
        reply.writeBytes(EbcdicConverter.toBytes(wide ? "3477" : "3179", CodePage.EBCDIC_037));
        reply.writeBytes(EbcdicConverter.toBytes(wide ? "FC " : "002", CodePage.EBCDIC_037));
        reply.write(0x02); // keyboard id: standard
        reply.write(0x00); // extended keyboard id
        reply.write(0x00); // reserved
        reply.writeBytes(new byte[] {0x00, 0x61, 0x50, 0x00}); // display serial number
        reply.write(0x01); // maximum number of input fields: 256
        reply.write(0x00);
        reply.write(0x00); // control unit customization
        reply.write(0x00); // reserved
        reply.write(0x00);
        reply.writeBytes(new byte[] {0x01, 0x10, 0x00, 0x00, 0x00}); // controller/display capability
        reply.writeBytes(new byte[7]); // reserved
        send(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_NO_OP, 0, reply.toByteArray()), "query reply");
    }

    /**
     * Answers Save Screen with an opaque token. The host hands the same bytes back in a
     * later Restore Screen command, at which point the locally saved screen is restored.
     */
    private void sendSaveScreenResponse() {
        int id = nextSaveId;
        nextSaveId = (nextSaveId + 1) & 0xFFFF;
        savedScreens.put(id, new SavedScreen(buffer.copyCells(), buffer.getCursor(), fieldMap.copy()));
        byte[] payload = {
            (byte) Tn5250Stream.ESC, (byte) Tn5250Stream.CMD_RESTORE_SCREEN,
            (byte) ((id >> 8) & 0xFF), (byte) (id & 0xFF)
        };
        send(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, payload), "save-screen response");
    }

    private void restoreScreen(byte[] data, int pos) {
        if (pos + 1 >= data.length) {
            log.warn("Restore Screen without a save token: {}", hexDump(data));
            return;
        }
        int id = ((data[pos] & 0xFF) << 8) | (data[pos + 1] & 0xFF);
        SavedScreen saved = savedScreens.remove(id);
        if (saved == null) {
            log.warn("Restore Screen for unknown save token {}", id);
            return;
        }
        buffer.restore(saved.cells(), saved.cursor());
        fieldMap.restoreFrom(saved.fields());
    }

    private void sendReadScreenResponse() {
        int rows = buffer.getRows();
        int cols = buffer.getCols();
        byte[] screen = new byte[rows * cols];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                screen[r * cols + c] = EbcdicConverter.toEbcdic(buffer.getCell(r, c).character(), codePage);
            }
        }
        send(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, screen), "read-screen response");
    }

    private void send(byte[] record, String what) {
        try {
            responseSender.send(record);
        } catch (IOException e) {
            log.warn("Failed to send {}: {}", what, e.getMessage());
            for (SessionListener listener : listeners) {
                listener.onError(e);
            }
        }
    }

    private void setKeyboardLocked(boolean locked, String reason) {
        boolean changed = keyboardLock.isLocked() != locked;
        if (locked) {
            keyboardLock.lock();
        } else {
            keyboardLock.unlock();
        }
        if (changed) {
            KeyboardLockEvent event = new KeyboardLockEvent(locked, reason);
            for (SessionListener listener : listeners) {
                listener.onKeyboardLock(event);
            }
        }
    }

    private static String hexDump(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 3);
        for (byte b : data) {
            sb.append(String.format("%02X ", b));
        }
        return sb.toString().trim();
    }
}
