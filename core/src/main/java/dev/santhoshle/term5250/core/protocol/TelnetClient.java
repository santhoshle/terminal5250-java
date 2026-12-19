package dev.santhoshle.term5250.core.protocol;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BlockingQueue;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.core.api.SessionListener;

/**
 * Raw Telnet transport (RFC 854/855/1091/1205) for a single TN5250 connection. Handles IAC
 * option negotiation, End-of-Record framing of inbound GDS records (handed off to a
 * {@link BlockingQueue} for the parser thread) and IAC byte-stuffing of outbound records.
 *
 * <p>{@link #connect()} opens the socket only; all Telnet negotiation happens inline inside
 * {@link #runReadLoop()} as the server-initiated {@code DO}/{@code WILL} sequence arrives,
 * so {@code runReadLoop()} must be run on a dedicated thread (conventionally named
 * {@code tn5250-network-0}) immediately after a successful {@code connect()}.
 */
public final class TelnetClient {

    private static final Logger log = LoggerFactory.getLogger(TelnetClient.class);

    private static final int IAC = 0xFF;
    private static final int WILL = 0xFB;
    private static final int WONT = 0xFC;
    private static final int DO = 0xFD;
    private static final int DONT = 0xFE;
    private static final int SB = 0xFA;
    private static final int SE = 0xF0;
    private static final int EOR = 0xEF;
    private static final int NOP = 0xF1;

    private static final int OPT_TRANSMIT_BINARY = 0;
    private static final int OPT_TERMINAL_TYPE = 24;
    private static final int OPT_END_OF_RECORD = 25;
    private static final int OPT_NEW_ENVIRON = 39;

    private static final int TERMINAL_TYPE_IS = 0;
    private static final int TERMINAL_TYPE_SEND = 1;
    private static final int ENVIRON_IS = 0;
    private static final int ENVIRON_SEND = 1;
    private static final int ENVIRON_VALUE = 1;
    private static final int ENVIRON_USERVAR = 3;

    private final String host;
    private final String terminalType;
    private final String deviceName;
    private final int port;
    private final boolean useTls;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final BlockingQueue<byte[]> recordQueue;
    private final List<SessionListener> listeners;
    private final Runnable onFatalError;
    private final Runnable onHostClosed;

    private volatile Socket socket;
    private volatile Socket connecting; // the socket being opened, so disconnect() can abort it
    private volatile OutputStream out;
    private volatile boolean running;
    private volatile boolean closed;

    public TelnetClient(String host, int port, boolean useTls, int connectTimeoutMs, int readTimeoutMs,
                         String terminalType, String deviceName,
                         BlockingQueue<byte[]> recordQueue, List<SessionListener> listeners,
                         Runnable onFatalError) {
        this(host, port, useTls, connectTimeoutMs, readTimeoutMs, terminalType, deviceName,
            recordQueue, listeners, onFatalError, null);
    }

    public TelnetClient(String host, int port, boolean useTls, int connectTimeoutMs, int readTimeoutMs,
                         String terminalType, String deviceName,
                         BlockingQueue<byte[]> recordQueue, List<SessionListener> listeners,
                         Runnable onFatalError, Runnable onHostClosed) {
        this.onHostClosed = onHostClosed;
        this.host = host;
        this.terminalType = terminalType;
        this.deviceName = deviceName == null ? "" : deviceName.trim();
        this.port = port;
        this.useTls = useTls;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.recordQueue = recordQueue;
        this.listeners = listeners;
        this.onFatalError = onFatalError;
    }

    public void connect() throws IOException {
        Socket rawSocket = new Socket();
        connecting = rawSocket;
        try {
            open(rawSocket);
        } catch (IOException | RuntimeException e) {
            closeQuietly(rawSocket);
            throw e;
        } finally {
            connecting = null;
        }
    }

    private void open(Socket rawSocket) throws IOException {
        rawSocket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
        Socket connected = rawSocket;
        if (useTls) {
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket tls = (SSLSocket) factory.createSocket(rawSocket, host, port, true);
            // A plain SSLSocket checks the certificate chain but not the host name.
            SSLParameters parameters = tls.getSSLParameters();
            parameters.setEndpointIdentificationAlgorithm("HTTPS");
            tls.setSSLParameters(parameters);
            tls.setSoTimeout(connectTimeoutMs);
            try {
                tls.startHandshake(); // so certificate problems fail connect() itself
            } catch (IOException e) {
                tls.close();
                throw e;
            }
            connected = tls;
        }
        connected.setSoTimeout(readTimeoutMs);
        if (closed) {
            throw new IOException("Disconnected while connecting");
        }
        this.socket = connected;
        this.out = connected.getOutputStream();
        this.running = true;
    }

    /**
     * Blocking read loop: strips Telnet IAC sequences (negotiating options inline as they
     * arrive), assembles End-of-Record-terminated byte ranges into complete GDS records and
     * enqueues them for the parser thread. Returns when the connection closes, the socket
     * is disconnected, or an unrecoverable I/O error occurs.
     */
    public void runReadLoop() {
        try {
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream recordBuffer = new ByteArrayOutputStream();
            while (running) {
                int b = in.read();
                if (b == -1) {
                    if (running && onHostClosed != null) {
                        log.info("Connection closed by {}:{}", host, port);
                        onHostClosed.run();
                    }
                    break;
                }
                if (b != IAC) {
                    recordBuffer.write(b);
                    continue;
                }
                int cmd = readByteOrThrow(in);
                switch (cmd) {
                    case DO -> handleDo(readByteOrThrow(in));
                    case DONT -> handleDont(readByteOrThrow(in));
                    case WILL -> handleWill(readByteOrThrow(in));
                    case WONT -> handleWont(readByteOrThrow(in));
                    case SB -> handleSubnegotiation(readSubnegotiation(in));
                    case EOR -> {
                        byte[] record = recordBuffer.toByteArray();
                        recordBuffer.reset();
                        if (record.length > 0) {
                            recordQueue.put(record);
                        }
                    }
                    case IAC -> recordBuffer.write(0xFF);
                    case NOP -> {
                        // ignored
                    }
                    default -> log.debug("Unhandled Telnet command 0x{}", Integer.toHexString(cmd));
                }
            }
        } catch (IOException e) {
            if (running) {
                log.warn("Network read failed for {}:{} - {}", host, port, e.getMessage());
                fireError(e);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            closeQuietly();
        }
    }

    /**
     * Sends one complete GDS record, byte-stuffing any literal 0xFF (IAC) byte as IAC IAC
     * before appending the terminating IAC EOR marker.
     */
    public void sendRecord(byte[] data) throws IOException {
        ByteArrayOutputStream stuffed = new ByteArrayOutputStream(data.length + 8);
        for (byte b : data) {
            stuffed.write(b);
            if ((b & 0xFF) == IAC) {
                stuffed.write(IAC);
            }
        }
        stuffed.write(IAC);
        stuffed.write(EOR);
        write(stuffed.toByteArray());
    }

    /**
     * Every write to the socket goes through here, from the network thread (negotiation) and
     * the parser or caller threads (records), so that two messages never interleave.
     */
    private synchronized void write(byte[] bytes) throws IOException {
        OutputStream target = out;
        if (target == null) {
            throw new IOException("TelnetClient is not connected");
        }
        target.write(bytes);
        target.flush();
    }

    public void disconnect() {
        closed = true;
        running = false;
        closeQuietly(connecting); // aborts a connect that is still in progress
        closeQuietly(socket);
    }

    private void handleDo(int option) throws IOException {
        switch (option) {
            case OPT_TERMINAL_TYPE, OPT_END_OF_RECORD, OPT_TRANSMIT_BINARY, OPT_NEW_ENVIRON -> sendCommand(WILL, option);
            default -> sendCommand(WONT, option);
        }
    }

    private void handleWill(int option) throws IOException {
        switch (option) {
            case OPT_TRANSMIT_BINARY, OPT_END_OF_RECORD -> sendCommand(DO, option);
            default -> sendCommand(DONT, option);
        }
    }

    private void handleWont(int option) {
        log.debug("Host WONT negotiate option {}", option);
    }

    private void handleDont(int option) {
        log.debug("Host DONT negotiate option {}", option);
    }

    private void handleSubnegotiation(byte[] payload) throws IOException {
        if (payload.length < 2) {
            return;
        }
        int option = payload[0] & 0xFF;
        int subCommand = payload[1] & 0xFF;
        if (option == OPT_TERMINAL_TYPE && subCommand == TERMINAL_TYPE_SEND) {
            sendTerminalType();
        } else if (option == OPT_NEW_ENVIRON && subCommand == ENVIRON_SEND) {
            sendNewEnviron();
        }
    }

    private void sendTerminalType() throws IOException {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        msg.write(IAC);
        msg.write(SB);
        msg.write(OPT_TERMINAL_TYPE);
        msg.write(TERMINAL_TYPE_IS);
        msg.write(terminalType.getBytes(StandardCharsets.US_ASCII));
        msg.write(IAC);
        msg.write(SE);
        write(msg.toByteArray());
    }

    /**
     * Answers a NEW-ENVIRON SEND (RFC 1572). When a device name is configured it is passed
     * as the {@code DEVNAME} user variable (RFC 2877), otherwise an empty IS lets the host
     * auto-assign a virtual device.
     */
    private void sendNewEnviron() throws IOException {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        msg.write(IAC);
        msg.write(SB);
        msg.write(OPT_NEW_ENVIRON);
        msg.write(ENVIRON_IS);
        if (!deviceName.isEmpty()) {
            msg.write(ENVIRON_USERVAR);
            msg.write("DEVNAME".getBytes(StandardCharsets.US_ASCII));
            msg.write(ENVIRON_VALUE);
            msg.write(deviceName.getBytes(StandardCharsets.US_ASCII));
        }
        msg.write(IAC);
        msg.write(SE);
        write(msg.toByteArray());
    }

    /**
     * Telnet terminal type for a screen size. IBM i only starts a 5250 session for real 5250
     * device types; anything else (including the generic {@code IBM-5250}) is refused.
     */
    public static String terminalTypeFor(int rows, int cols) {
        return cols > 80 || rows > 24 ? "IBM-3477-FC" : "IBM-3179-2";
    }

    private void sendCommand(int command, int option) throws IOException {
        write(new byte[] {(byte) IAC, (byte) command, (byte) option});
    }

    /** Reads subnegotiation payload bytes up to (not including) the terminating IAC SE. */
    private static byte[] readSubnegotiation(InputStream in) throws IOException {
        ByteArrayOutputStream sb = new ByteArrayOutputStream();
        while (true) {
            int b = readByteOrThrow(in);
            if (b != IAC) {
                sb.write(b);
                continue;
            }
            int next = readByteOrThrow(in);
            if (next == SE) {
                return sb.toByteArray();
            }
            if (next == IAC) {
                sb.write(IAC);
            }
            // Any other command byte spliced into a subnegotiation is unexpected; drop it.
        }
    }

    private static int readByteOrThrow(InputStream in) throws IOException {
        int b = in.read();
        if (b == -1) {
            throw new EOFException("Connection closed by host during Telnet negotiation");
        }
        return b;
    }

    private void fireError(Throwable error) {
        for (SessionListener listener : listeners) {
            listener.onError(error);
        }
        if (onFatalError != null) {
            onFatalError.run();
        }
    }

    private void closeQuietly() {
        closeQuietly(socket);
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException e) {
                log.debug("Error closing socket: {}", e.getMessage());
            }
        }
    }
}
