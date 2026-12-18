package dev.santhoshle.term5250.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.core.codec.EbcdicConverter;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.protocol.Tn5250Stream;

/**
 * A minimal TCP server that plays the AS/400 side of a TN5250 Telnet negotiation and
 * replays canned Write-To-Display records for tests. Not a JUnit test class itself — a
 * reusable fixture used by integration tests in this module.
 */
public final class MockAs400Server implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(MockAs400Server.class);

    private static final int IAC = 0xFF;
    private static final int WILL = 0xFB;
    private static final int WONT = 0xFC;
    private static final int DO = 0xFD;
    private static final int DONT = 0xFE;
    private static final int SB = 0xFA;
    private static final int SE = 0xF0;
    private static final int EOR = 0xEF;

    private static final int OPT_TRANSMIT_BINARY = 0;
    private static final int OPT_TERMINAL_TYPE = 24;
    private static final int OPT_END_OF_RECORD = 25;
    private static final int TERMINAL_TYPE_SEND = 1;

    private final ServerSocket serverSocket;
    private final Thread serverThread;
    private final List<byte[]> pendingScreens = new ArrayList<>();

    private volatile boolean negotiated;
    private volatile OutputStream clientOut;
    private volatile Socket clientSocket;
    private volatile byte[] lastAidSent;

    public MockAs400Server() throws IOException {
        this.serverSocket = new ServerSocket(0);
        this.serverThread = new Thread(this::runServer, "mock-as400-server");
        this.serverThread.setDaemon(true);
        this.serverThread.start();
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    /** Queues a 5250 command stream (ESC-prefixed commands) to send to the client in one GDS record. */
    public synchronized void queueScreen(byte[] wtdRecord) {
        if (negotiated && clientOut != null) {
            try {
                writeScreenRecord(clientOut, wtdRecord);
            } catch (IOException e) {
                log.warn("Failed to send queued screen: {}", e.getMessage());
            }
        } else {
            pendingScreens.add(wtdRecord);
        }
    }

    public byte[] getLastAidSent() {
        return lastAidSent;
    }

    @Override
    public void close() {
        try {
            serverSocket.close();
        } catch (IOException e) {
            log.debug("Error closing server socket: {}", e.getMessage());
        }
        Socket cs = clientSocket;
        if (cs != null) {
            try {
                cs.close();
            } catch (IOException e) {
                log.debug("Error closing client socket: {}", e.getMessage());
            }
        }
        serverThread.interrupt();
    }

    private void runServer() {
        try (Socket client = serverSocket.accept()) {
            this.clientSocket = client;
            InputStream in = client.getInputStream();
            OutputStream out = client.getOutputStream();
            this.clientOut = out;

            sendCommand(out, DO, OPT_TERMINAL_TYPE);
            sendTerminalTypeSend(out);
            sendCommand(out, DO, OPT_END_OF_RECORD);
            sendCommand(out, DO, OPT_TRANSMIT_BINARY);

            synchronized (this) {
                negotiated = true;
                for (byte[] pending : pendingScreens) {
                    writeScreenRecord(out, pending);
                }
                pendingScreens.clear();
            }

            ByteArrayOutputStream recordBuffer = new ByteArrayOutputStream();
            while (true) {
                int b = in.read();
                if (b == -1) {
                    break;
                }
                if (b != IAC) {
                    recordBuffer.write(b);
                    continue;
                }
                int cmd = in.read();
                if (cmd == -1) {
                    break;
                }
                switch (cmd) {
                    case WILL, WONT, DO, DONT -> in.read(); // consume option byte, no reply needed here
                    case SB -> readSubnegotiation(in);
                    case EOR -> {
                        byte[] record = recordBuffer.toByteArray();
                        recordBuffer.reset();
                        if (record.length > 0) {
                            this.lastAidSent = record;
                        }
                    }
                    case IAC -> recordBuffer.write(0xFF);
                    default -> log.debug("Unhandled Telnet command 0x{}", Integer.toHexString(cmd));
                }
            }
        } catch (IOException e) {
            log.debug("Mock AS/400 server connection ended: {}", e.getMessage());
        }
    }

    private static void sendCommand(OutputStream out, int cmd, int option) throws IOException {
        out.write(IAC);
        out.write(cmd);
        out.write(option);
        out.flush();
    }

    private static void sendTerminalTypeSend(OutputStream out) throws IOException {
        out.write(IAC);
        out.write(SB);
        out.write(OPT_TERMINAL_TYPE);
        out.write(TERMINAL_TYPE_SEND);
        out.write(IAC);
        out.write(SE);
        out.flush();
    }

    private static byte[] readSubnegotiation(InputStream in) throws IOException {
        ByteArrayOutputStream sb = new ByteArrayOutputStream();
        while (true) {
            int b = in.read();
            if (b == -1) {
                return sb.toByteArray();
            }
            if (b != IAC) {
                sb.write(b);
                continue;
            }
            int next = in.read();
            if (next == -1 || next == SE) {
                return sb.toByteArray();
            }
            if (next == IAC) {
                sb.write(IAC);
            }
        }
    }

    private static void writeScreenRecord(OutputStream out, byte[] wtdPayload) throws IOException {
        byte[] gds = Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, wtdPayload);
        ByteArrayOutputStream framed = new ByteArrayOutputStream(gds.length + 8);
        for (byte b : gds) {
            framed.write(b);
            if ((b & 0xFF) == IAC) {
                framed.write(IAC);
            }
        }
        framed.write(IAC);
        framed.write(EOR);
        out.write(framed.toByteArray());
        out.flush();
    }

    /**
     * A screen with a signed numeric field (row 5, length 6) and a zero-filled right-adjusted
     * field (row 7, length 4), both starting at column 10 (0-based).
     */
    public static byte[] buildNumericScreen() {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        stream.writeBytes(new byte[] {0x04, 0x40});
        stream.writeBytes(new byte[] {0x04, 0x11, 0x00, 0x08});
        stream.writeBytes(new byte[] {0x11, 6, 10});
        stream.writeBytes(new byte[] {0x1D, 0x47, 0x00, 0x24, 0x00, 0x06}); // signed numeric
        stream.writeBytes(new byte[] {0x11, 8, 10});
        stream.writeBytes(new byte[] {0x1D, 0x40, 0x05, 0x24, 0x00, 0x04}); // right adjust, zero fill
        stream.writeBytes(new byte[] {0x04, 0x52, 0x00, 0x00});
        return stream.toByteArray();
    }

    /**
     * A screen with a mandatory-enter field (row 5) and an auto-enter field (row 7), both two
     * characters long and starting at column 10 (0-based).
     */
    public static byte[] buildRulesScreen() {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        stream.writeBytes(new byte[] {0x04, 0x40});
        stream.writeBytes(new byte[] {0x04, 0x11, 0x00, 0x08});
        stream.writeBytes(new byte[] {0x11, 6, 10});
        stream.writeBytes(new byte[] {0x1D, 0x40, 0x08, 0x24, 0x00, 0x02}); // mandatory enter
        stream.writeBytes(new byte[] {0x11, 8, 10});
        stream.writeBytes(new byte[] {0x1D, 0x40, (byte) 0x80, 0x24, 0x00, 0x02}); // auto enter
        stream.writeBytes(new byte[] {0x04, 0x52, 0x00, 0x00});
        return stream.toByteArray();
    }

    /**
     * Builds a minimal 5250 command stream: Clear Unit, then a Write To Display that defines
     * one 16-character input field at row 5, col 10 (0-based) containing "Hello 5250 World"
     * with the cursor on it, followed by Read MDT Fields.
     */
    public static byte[] buildHelloScreen() {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        stream.writeBytes(new byte[] {0x04, 0x40});              // Clear Unit
        stream.writeBytes(new byte[] {0x04, 0x11, 0x00, 0x08});  // WTD, CC2 = unlock keyboard
        stream.writeBytes(new byte[] {0x11, 6, 10});             // SBA row 6 col 10 (1-based)
        stream.writeBytes(new byte[] {0x1D, 0x40, 0x00, 0x24, 0x00, 0x10}); // SF input, length 16
        stream.writeBytes(EbcdicConverter.toBytes("Hello 5250 World", CodePage.EBCDIC_037));
        stream.write(0x20);                                      // end-of-field attribute
        stream.writeBytes(new byte[] {0x13, 6, 11});             // IC on the field's first position
        stream.writeBytes(new byte[] {0x04, 0x52, 0x00, 0x00});  // Read MDT Fields
        return stream.toByteArray();
    }
}
