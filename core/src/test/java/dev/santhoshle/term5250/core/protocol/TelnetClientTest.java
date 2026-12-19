package dev.santhoshle.term5250.core.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import dev.santhoshle.term5250.core.api.SessionListener;

/**
 * Verifies the client-side half of the TN5250 Telnet negotiation handshake against a real
 * loopback socket pair playing the server role.
 */
class TelnetClientTest {

    private static final int IAC = 0xFF;
    private static final int WILL = 0xFB;
    private static final int DO = 0xFD;
    private static final int SB = 0xFA;
    private static final int SE = 0xF0;

    private static final int OPT_TRANSMIT_BINARY = 0;
    private static final int OPT_TERMINAL_TYPE = 24;
    private static final int OPT_END_OF_RECORD = 25;
    private static final int OPT_NEW_ENVIRON = 39;

    @Test
    @Timeout(10)
    void respondsToServerNegotiationWithDocumentedSequence() throws Exception {
        try (ServerSocket serverSocket = new ServerSocket(0)) {
            int port = serverSocket.getLocalPort();
            List<SessionListener> listeners = new ArrayList<>();
            TelnetClient client = new TelnetClient("127.0.0.1", port, false, 5_000, 5_000, "IBM-3179-2", "",
                new LinkedBlockingQueue<>(), listeners, () -> { });

            client.connect();
            Thread readerThread = new Thread(client::runReadLoop, "test-tn5250-network");
            readerThread.setDaemon(true);
            readerThread.start();

            try (Socket serverSide = serverSocket.accept()) {
                InputStream in = serverSide.getInputStream();
                OutputStream out = serverSide.getOutputStream();

                out.write(new byte[] {(byte) IAC, (byte) DO, (byte) OPT_TERMINAL_TYPE});
                out.flush();
                assertArrayEquals(new byte[] {(byte) IAC, (byte) WILL, (byte) OPT_TERMINAL_TYPE},
                    in.readNBytes(3));

                out.write(new byte[] {(byte) IAC, (byte) SB, (byte) OPT_TERMINAL_TYPE, 1, (byte) IAC, (byte) SE});
                out.flush();
                byte[] expectedTerminalType = concat(
                    new byte[] {(byte) IAC, (byte) SB, (byte) OPT_TERMINAL_TYPE, 0},
                    "IBM-3179-2".getBytes(StandardCharsets.US_ASCII),
                    new byte[] {(byte) IAC, (byte) SE});
                assertArrayEquals(expectedTerminalType, in.readNBytes(expectedTerminalType.length));

                out.write(new byte[] {(byte) IAC, (byte) DO, (byte) OPT_END_OF_RECORD});
                out.flush();
                assertArrayEquals(new byte[] {(byte) IAC, (byte) WILL, (byte) OPT_END_OF_RECORD},
                    in.readNBytes(3));

                out.write(new byte[] {(byte) IAC, (byte) DO, (byte) OPT_TRANSMIT_BINARY});
                out.flush();
                assertArrayEquals(new byte[] {(byte) IAC, (byte) WILL, (byte) OPT_TRANSMIT_BINARY},
                    in.readNBytes(3));

                out.write(new byte[] {(byte) IAC, (byte) DO, (byte) OPT_NEW_ENVIRON});
                out.flush();
                assertArrayEquals(new byte[] {(byte) IAC, (byte) WILL, (byte) OPT_NEW_ENVIRON},
                    in.readNBytes(3));

                out.write(new byte[] {(byte) IAC, (byte) SB, (byte) OPT_NEW_ENVIRON, 1, 3, 'X', (byte) IAC, (byte) SE});
                out.flush();
                assertArrayEquals(new byte[] {(byte) IAC, (byte) SB, (byte) OPT_NEW_ENVIRON, 0, (byte) IAC, (byte) SE},
                    in.readNBytes(6));
            } finally {
                client.disconnect();
            }
        }
    }

    private static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] part : parts) {
            total += part.length;
        }
        byte[] result = new byte[total];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }
        return result;
    }

    @Test
    @Timeout(10)
    void connectFailsWhenDisconnectedFirst() throws Exception {
        try (ServerSocket serverSocket = new ServerSocket(0)) {
            TelnetClient client = new TelnetClient("127.0.0.1", serverSocket.getLocalPort(), false, 5_000, 0,
                "IBM-3179-2", "", new LinkedBlockingQueue<>(), new ArrayList<>(), () -> { });

            client.disconnect();

            org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, client::connect);
        }
    }
}
