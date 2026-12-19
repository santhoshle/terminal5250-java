package dev.santhoshle.term5250.core.session;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.core.api.ScreenField;
import dev.santhoshle.term5250.core.api.SessionListener;
import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.api.TerminalSession;
import dev.santhoshle.term5250.core.codec.EbcdicConverter;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.config.SessionConfig;
import dev.santhoshle.term5250.core.event.KeyboardLockEvent;
import dev.santhoshle.term5250.core.event.ScreenUpdateEvent;
import dev.santhoshle.term5250.core.event.SessionStateEvent;
import dev.santhoshle.term5250.core.keyboard.EditKey;
import dev.santhoshle.term5250.core.keyboard.KeyboardLock;
import dev.santhoshle.term5250.core.protocol.AidKey;
import dev.santhoshle.term5250.core.protocol.DataStreamParser;
import dev.santhoshle.term5250.core.protocol.TelnetClient;
import dev.santhoshle.term5250.core.protocol.Tn5250Stream;
import dev.santhoshle.term5250.core.screen.CursorPosition;
import dev.santhoshle.term5250.core.screen.FieldMap;
import dev.santhoshle.term5250.core.screen.ScreenBuffer;

/**
 * Default {@link TerminalSession} implementation. Owns a two-thread executor per the
 * project's threading model: a network thread ({@code tn5250-network-0}) that runs
 * {@link TelnetClient}'s blocking read loop, and a parser thread ({@code tn5250-parser-0})
 * that drains framed GDS records from a queue and feeds them to a {@link DataStreamParser}.
 * {@link SessionListener} callbacks fired from within screen updates run synchronously on
 * the parser thread; the keyboard-lock event fired directly from {@link #sendKey} runs
 * synchronously on the caller's own thread, since it is a direct, local consequence of that
 * call rather than something arriving from the network.
 */
public final class DefaultTerminalSession implements TerminalSession {

    private static final Logger log = LoggerFactory.getLogger(DefaultTerminalSession.class);

    private final List<SessionListener> listeners = new CopyOnWriteArrayList<>();
    private final KeyboardLock keyboardLock = new KeyboardLock();
    // Held while a host record is applied and while a local edit or AID send reads or changes
    // the screen, so neither sees the other half done. Always taken before any listener lock.
    private final ReentrantLock screenLock = new ReentrantLock();

    private volatile SessionState state = SessionState.DISCONNECTED;
    private volatile SessionConfig config;
    private volatile ScreenBuffer screenBuffer = new ScreenBuffer(24, 80);
    private volatile FieldMap fieldMap = new FieldMap();
    private volatile TelnetClient telnetClient;
    private volatile DataStreamParser parser;
    private volatile ExecutorService executor;
    private volatile LinkedBlockingQueue<byte[]> recordQueue;

    @Override
    public void connect(SessionConfig config) throws IOException {
        if (state == SessionState.CONNECTED || state == SessionState.CONNECTING) {
            throw new IllegalStateException("Session is already " + state);
        }

        shutdownExecutor();
        keyboardLock.unlock();
        this.config = config;
        this.screenBuffer = new ScreenBuffer(config.rows(), config.cols());
        this.fieldMap = new FieldMap();
        this.recordQueue = new LinkedBlockingQueue<>();

        transitionTo(SessionState.CONNECTING);

        this.executor = Executors.newFixedThreadPool(2, new NamedThreadFactory());
        TelnetClient client = new TelnetClient(config.host(), config.port(), config.useTls(),
            config.connectTimeoutMs(), config.readTimeoutMs(),
            TelnetClient.terminalTypeFor(config.rows(), config.cols()), config.deviceName(),
            recordQueue, listeners, () -> transitionTo(SessionState.ERROR),
            () -> transitionTo(SessionState.DISCONNECTED));
        this.telnetClient = client;
        this.parser = new DataStreamParser(screenBuffer, fieldMap, config.codePage(), keyboardLock,
            listeners, client::sendRecord);

        ExecutorService threads = this.executor;
        try {
            client.connect();
        } catch (IOException e) {
            if (state != SessionState.CONNECTING) {
                // disconnect() ran while we were connecting: that is not an error
                shutdown(threads);
                throw new IOException("Disconnected while connecting", e);
            }
            for (SessionListener listener : listeners) {
                listener.onError(e);
            }
            transitionTo(SessionState.ERROR);
            shutdown(threads);
            throw e;
        }

        // Announce CONNECTED before the read loop starts, so an immediate close by the host
        // cannot be overwritten by it.
        synchronized (this) {
            if (state != SessionState.CONNECTING || this.executor != threads) {
                client.disconnect(); // disconnect() ran while we were connecting
                shutdown(threads);
                throw new IOException("Disconnected while connecting");
            }
            transitionTo(SessionState.CONNECTED);
        }

        try {
            threads.execute(client::runReadLoop);
            threads.execute(this::parserLoop);
        } catch (RejectedExecutionException e) {
            client.disconnect();
            throw new IOException("Disconnected while connecting", e);
        }
    }

    private void parserLoop() {
        try {
            while (true) {
                byte[] record = recordQueue.take();
                screenLock.lock();
                try {
                    parser.parseRecord(record);
                } catch (RuntimeException e) {
                    // Top-level boundary of the parser thread: a failing record or listener
                    // must not end screen updates for the rest of the session.
                    log.warn("Error while processing a host record: {}", e.toString());
                    reportError(e);
                } finally {
                    screenLock.unlock();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void reportError(Throwable error) {
        for (SessionListener listener : listeners) {
            try {
                listener.onError(error);
            } catch (RuntimeException e) {
                log.warn("Listener failed while handling an error: {}", e.toString());
            }
        }
    }

    @Override
    public void disconnect() {
        TelnetClient client = this.telnetClient;
        boolean alreadyDisconnected;
        synchronized (this) {
            alreadyDisconnected = state == SessionState.DISCONNECTED;
            if (!alreadyDisconnected && state == SessionState.CONNECTING) {
                // connect() is blocked in the socket: the new state makes it give up
                transitionTo(SessionState.DISCONNECTED);
            }
        }
        if (alreadyDisconnected) {
            shutdownExecutor(); // the host may have closed the connection, leaving the parser thread
            return;
        }
        if (client != null) {
            client.disconnect();
        }
        shutdownExecutor();
        if (state != SessionState.DISCONNECTED) {
            transitionTo(SessionState.DISCONNECTED);
        }
    }

    private void shutdownExecutor() {
        shutdown(this.executor);
    }

    private void shutdown(ExecutorService ex) {
        if (ex == null) {
            return;
        }
        ex.shutdownNow();
        try {
            if (!ex.awaitTermination(2, TimeUnit.SECONDS)) {
                log.warn("Session executor did not terminate within the shutdown timeout");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void sendKey(AidKey aid) {
        screenLock.lock();
        try {
            sendKeyLocked(aid);
        } finally {
            screenLock.unlock();
        }
    }

    private void sendKeyLocked(AidKey aid) {
        if (state != SessionState.CONNECTED) {
            log.warn("Cannot send key {} while session is {}", aid, state);
            return;
        }

        if (aid == AidKey.ATTN) {
            // Interrupts the running program, so it goes out even while the keyboard is
            // locked. The lock is left alone: the host may not react at all.
            sendRecord(aid, Tn5250Stream.wrapGds(
                Tn5250Stream.OPCODE_NO_OP, Tn5250Stream.FLAG_ATTENTION, new byte[0]));
            return;
        }

        if (keyboardLock.isLocked() && aid != AidKey.SYS_REQ) {
            log.debug("Keyboard is locked; ignoring {}", aid);
            return;
        }

        clearErrorMessage();

        if (carriesData(aid)) {
            FieldEditor editor = editor();
            editor.adjustPendingFields();
            // Only Enter is checked: the host may mark any function key as one that leaves
            // without sending data, and that key must not be blocked.
            boolean ready = aid != AidKey.ENTER || editor.readyForEnter();
            notifyScreenUpdate();
            if (!ready) {
                fireOperatorError(editor.error());
                return;
            }
        }

        keyboardLock.lock();
        fireKeyboardLock(true, "AID " + aid + " sent");

        byte[] record = aid == AidKey.SYS_REQ
            ? Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_NO_OP, Tn5250Stream.FLAG_SYS_REQ, new byte[0])
            : Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, buildAidPayload(aid));
        sendRecord(aid, record);
    }

    private void sendRecord(AidKey aid, byte[] record) {
        try {
            telnetClient.sendRecord(record);
        } catch (IOException e) {
            log.warn("Failed to send AID {}: {}", aid, e.getMessage());
            for (SessionListener listener : listeners) {
                listener.onError(e);
            }
        }
    }

    /**
     * Builds the inbound 5250 data for an AID key: 1-based cursor row and column, the AID
     * byte, then the field data the host's pending Read command asks for. Read MDT Fields
     * sends each modified field as SBA + data (trailing blanks trimmed); Read Input Fields
     * sends every input field's full contents back to back. Keys that never carry data
     * (Help, Print, Clear, Record Backspace) send the header only.
     */
    private byte[] buildAidPayload(AidKey aid) {
        ScreenBuffer buffer = this.screenBuffer;
        CodePage codePage = config.codePage();
        CursorPosition cursor = buffer.getCursor();

        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write(cursor.row() + 1);
        payload.write(cursor.col() + 1);
        payload.write(aid.code);

        if (!carriesData(aid)) {
            return payload.toByteArray();
        }

        boolean allInputFields = parser.getPendingReadCommand() == Tn5250Stream.CMD_READ_INPUT_FIELDS;
        for (ScreenField field : this.fieldMap.getFields()) {
            if (field.isProtected()) {
                continue;
            }
            if (allInputFields) {
                payload.writeBytes(fieldBytes(field, false, codePage));
            } else if (field.isModified()) {
                payload.write(0x11); // SBA
                payload.write(field.getStartRow() + 1);
                payload.write(field.getStartCol() + 1);
                payload.writeBytes(fieldBytes(field, true, codePage));
            }
        }
        return payload.toByteArray();
    }

    private static boolean carriesData(AidKey aid) {
        return switch (aid) {
            case HELP, PRINT, CLEAR, RECORD_BS, SYS_REQ, ATTN -> false;
            default -> true;
        };
    }

    /**
     * A field's contents as the host expects them. The sign position of a signed numeric
     * field is not sent; a negative value is flagged by giving the last digit zone D.
     */
    private static byte[] fieldBytes(ScreenField field, boolean trim, CodePage codePage) {
        String value = field.getValue();
        boolean negative = false;
        if (field.getFormat().signedNumeric()) {
            negative = value.charAt(value.length() - 1) == '-';
            value = value.substring(0, value.length() - 1);
        }
        byte[] bytes = EbcdicConverter.toBytes(trim ? value.stripTrailing() : value, codePage);
        if (negative && bytes.length > 0 && (bytes[bytes.length - 1] & 0xF0) == 0xF0) {
            bytes[bytes.length - 1] = (byte) (0xD0 | (bytes[bytes.length - 1] & 0x0F));
        }
        return bytes;
    }

    @Override
    public void sendKeys(String text) {
        screenLock.lock();
        try {
            sendKeysLocked(text);
        } finally {
            screenLock.unlock();
        }
    }

    private void sendKeysLocked(String text) {
        if (acceptsInput()) {
            // Typing over a host error message would mix it into the field's value.
            clearErrorMessage();
            FieldEditor editor = editor();
            boolean changed = editor.type(text);
            finishEdit(editor, changed);
        }
    }

    @Override
    public void edit(EditKey key) {
        screenLock.lock();
        try {
            editLocked(key);
        } finally {
            screenLock.unlock();
        }
    }

    private void editLocked(EditKey key) {
        if (key == EditKey.RESET) {
            clearErrorMessage();
            if (keyboardLock.isLocked()) {
                keyboardLock.unlock();
                fireKeyboardLock(false, "reset by user");
            }
        } else if (acceptsInput()) {
            if (changesText(key)) {
                clearErrorMessage();
            }
            FieldEditor editor = editor();
            editor.apply(key);
            finishEdit(editor, true);
        }
    }

    @Override
    public void moveCursor(int row, int col) {
        screenLock.lock();
        try {
            moveCursorLocked(row, col);
        } finally {
            screenLock.unlock();
        }
    }

    private void moveCursorLocked(int row, int col) {
        ScreenBuffer buffer = this.screenBuffer;
        if (acceptsInput() && row >= 0 && row < buffer.getRows() && col >= 0 && col < buffer.getCols()) {
            editor().moveTo(buffer.address(row, col));
            notifyScreenUpdate();
        }
    }

    @Override
    public boolean isKeyboardLocked() {
        return keyboardLock.isLocked();
    }

    @Override
    public void setFieldValue(int fieldIndex, String value) {
        screenLock.lock();
        try {
            setFieldValueLocked(fieldIndex, value);
        } finally {
            screenLock.unlock();
        }
    }

    private void setFieldValueLocked(int fieldIndex, String value) {
        if (!acceptsInput()) {
            return;
        }
        List<ScreenField> fields = this.fieldMap.getFields();
        if (fieldIndex < 0 || fieldIndex >= fields.size()) {
            throw new IndexOutOfBoundsException("No field at index " + fieldIndex);
        }
        ScreenField field = fields.get(fieldIndex);
        clearErrorMessage();
        screenBuffer.setCursor(field.getStartRow(), field.getStartCol());
        if (!field.isProtected() && editor().type(padTo(value, field.getLength()))) {
            notifyScreenUpdate();
        }
    }

    private static boolean changesText(EditKey key) {
        return switch (key) {
            case BACKSPACE, DELETE, FIELD_EXIT, FIELD_PLUS, FIELD_MINUS -> true;
            default -> false;
        };
    }

    private void clearErrorMessage() {
        DataStreamParser current = this.parser;
        if (current != null && current.clearErrorMessage()) {
            notifyScreenUpdate();
        }
    }

    private boolean acceptsInput() {
        return state == SessionState.CONNECTED && !keyboardLock.isLocked();
    }

    private FieldEditor editor() {
        return new FieldEditor(screenBuffer, fieldMap, config.codePage());
    }

    private void finishEdit(FieldEditor editor, boolean changed) {
        if (changed) {
            notifyScreenUpdate();
        }
        if (editor.error() != null) {
            fireOperatorError(editor.error());
        }
        if (editor.autoEnterRequested()) {
            sendKey(AidKey.ENTER);
        }
    }

    private void fireOperatorError(String message) {
        for (SessionListener listener : listeners) {
            listener.onOperatorError(message);
        }
    }

    private void fireKeyboardLock(boolean locked, String reason) {
        KeyboardLockEvent event = new KeyboardLockEvent(locked, reason);
        for (SessionListener listener : listeners) {
            listener.onKeyboardLock(event);
        }
    }

    /**
     * Local edits (typed characters, programmatic field writes) change the screen without any
     * host traffic, so listeners must be told explicitly or the UI never redraws them.
     */
    private void notifyScreenUpdate() {
        ScreenUpdateEvent event = new ScreenUpdateEvent(
            screenBuffer.snapshot(fieldMap.getFields()));
        for (SessionListener listener : listeners) {
            listener.onScreenUpdate(event);
        }
    }

    private static String padTo(String value, int length) {
        if (value.length() >= length) {
            return value.substring(0, length);
        }
        StringBuilder sb = new StringBuilder(value);
        while (sb.length() < length) {
            sb.append(' ');
        }
        return sb.toString();
    }

    @Override
    public TerminalScreen getScreen() {
        return screenBuffer.snapshot(fieldMap.getFields());
    }

    @Override
    public SessionState getState() {
        return state;
    }

    @Override
    public void addListener(SessionListener listener) {
        listeners.add(listener);
    }

    @Override
    public void removeListener(SessionListener listener) {
        listeners.remove(listener);
    }

    private void transitionTo(SessionState newState) {
        SessionState previous = this.state;
        this.state = newState;
        SessionStateEvent event = new SessionStateEvent(previous, newState);
        for (SessionListener listener : listeners) {
            listener.onStateChange(event);
        }
    }

    private static final class NamedThreadFactory implements ThreadFactory {
        private static final String[] NAMES = {"tn5250-network-0", "tn5250-parser-0"};
        private final AtomicInteger count = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            int index = count.getAndIncrement();
            String name = index < NAMES.length ? NAMES[index] : "tn5250-worker-" + index;
            Thread thread = new Thread(r, name);
            thread.setDaemon(true);
            return thread;
        }
    }
}
