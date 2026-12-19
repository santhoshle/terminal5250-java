package dev.santhoshle.term5250.core.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.api.ScreenField;
import dev.santhoshle.term5250.core.api.SessionListener;
import dev.santhoshle.term5250.core.api.TerminalScreen;
import dev.santhoshle.term5250.core.codec.EbcdicConverter;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.event.KeyboardLockEvent;
import dev.santhoshle.term5250.core.event.ScreenUpdateEvent;
import dev.santhoshle.term5250.core.event.SessionStateEvent;
import dev.santhoshle.term5250.core.keyboard.KeyboardLock;
import dev.santhoshle.term5250.core.screen.CellAttribute;
import dev.santhoshle.term5250.core.screen.FieldMap;
import dev.santhoshle.term5250.core.screen.ScreenBuffer;

class DataStreamParserTest {

    private ScreenBuffer buffer;
    private FieldMap fieldMap;
    private KeyboardLock keyboardLock;
    private List<ScreenUpdateEvent> received;
    private List<byte[]> responses;
    private DataStreamParser parser;

    @BeforeEach
    void setUp() {
        buffer = new ScreenBuffer(24, 80);
        fieldMap = new FieldMap();
        keyboardLock = new KeyboardLock();
        keyboardLock.lock();
        received = new ArrayList<>();
        responses = new ArrayList<>();
        List<SessionListener> listeners = new ArrayList<>();
        listeners.add(new SessionListener() {
            @Override
            public void onScreenUpdate(ScreenUpdateEvent event) {
                received.add(event);
            }

            @Override
            public void onStateChange(SessionStateEvent event) {
            }

            @Override
            public void onKeyboardLock(KeyboardLockEvent event) {
            }

            @Override
            public void onError(Throwable error) {
            }
        });
        parser = new DataStreamParser(buffer, fieldMap, CodePage.EBCDIC_037, keyboardLock, listeners, responses::add);
    }

    private static byte[] ebcdic(String text) {
        return EbcdicConverter.toBytes(text, CodePage.EBCDIC_037);
    }

    @Test
    void parsesClearUnitAndWriteToDisplayOrders() {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.writeBytes(new byte[] {0x04, 0x40});                  // Clear Unit
        s.writeBytes(new byte[] {0x04, 0x11, 0x00, 0x08});      // WTD, CC2 = unlock keyboard
        s.writeBytes(new byte[] {0x11, 1, 1});                  // SBA row 1 col 1
        s.write(0x22);                                          // attribute: white
        s.writeBytes(ebcdic("HELLO"));
        s.writeBytes(new byte[] {0x11, 3, 10});                 // SBA row 3 col 10
        s.writeBytes(new byte[] {0x1D, 0x40, 0x00, 0x24, 0x00, 0x05}); // SF input, green underline, len 5
        s.writeBytes(new byte[] {0x02, 3, 30});                 // RA to row 3 col 30 ...
        s.writeBytes(ebcdic("X"));                              // ... with 'X'
        s.writeBytes(new byte[] {0x13, 3, 11});                 // IC row 3 col 11

        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, s.toByteArray()));

        TerminalScreen screen = buffer.snapshot(fieldMap.getFields());
        assertEquals(" HELLO", screen.getText(0, 0, 6));
        assertEquals(CellAttribute.Color.WHITE, screen.getCell(0, 1).attribute().displayColor());
        assertEquals(2, buffer.getCursor().row());
        assertEquals(10, buffer.getCursor().col());
        for (int col = 10; col <= 29; col++) {
            assertEquals('X', buffer.getCell(2, col).character(), "col " + col);
        }
        assertEquals(' ', buffer.getCell(2, 30).character());

        List<ScreenField> fields = fieldMap.getFields();
        assertEquals(1, fields.size());
        assertEquals(2, fields.get(0).getStartRow());
        assertEquals(10, fields.get(0).getStartCol());
        assertEquals(5, fields.get(0).getLength());
        assertFalse(fields.get(0).isProtected());
        assertTrue(fields.get(0).getAttribute().underline());

        assertFalse(keyboardLock.isLocked());
        assertEquals(1, received.size());
    }

    @Test
    void attributePositionIsAPlainBlank() {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.writeBytes(new byte[] {0x04, 0x40});                  // Clear Unit
        s.writeBytes(new byte[] {0x04, 0x11, 0x00, 0x08});      // WTD
        s.writeBytes(new byte[] {0x11, 1, 80});                 // SBA row 1 col 80
        s.write(0x21);                                          // reverse-video attribute
        s.writeBytes(ebcdic("TEXT"));

        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, s.toByteArray()));

        assertFalse(buffer.getCell(0, 79).attribute().reverseVideo());
        assertTrue(buffer.getCell(1, 0).attribute().reverseVideo());
    }

    @Test
    void truncatedRecordStillNotifiesAndUnlocks() {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.writeBytes(new byte[] {0x04, 0x40});                  // Clear Unit
        s.writeBytes(new byte[] {0x04, 0x11, 0x00});            // WTD cut off before CC2

        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, s.toByteArray()));

        assertEquals(1, received.size());
        assertFalse(keyboardLock.isLocked());
    }

    @Test
    void decodesRealPub400SignonScreen() throws Exception {
        byte[] record;
        try (InputStream in = getClass().getResourceAsStream("/streams/signon_pub400.bin")) {
            assertNotNull(in, "fixture missing");
            record = in.readAllBytes();
        }

        parser.parseRecord(record);

        assertEquals(1, received.size());
        TerminalScreen screen = received.get(0).screen();
        assertTrue(screen.getText(0, 0, 80).contains("Welcome to PUB400.COM"));
        assertTrue(screen.getText(4, 0, 80).startsWith("Your user name:"));
        assertTrue(screen.getText(23, 0, 80).contains("COPYRIGHT IBM"));

        List<ScreenField> fields = screen.getFields();
        assertEquals(2, fields.size());
        ScreenField user = fields.get(0);
        assertEquals(4, user.getStartRow());
        assertEquals(24, user.getStartCol());
        assertEquals(10, user.getLength());
        assertTrue(user.getAttribute().underline());
        ScreenField password = fields.get(1);
        assertEquals(128, password.getLength());
        assertTrue(password.getAttribute().nonDisplay());

        // No IC order on this screen: the cursor homes to the first input field.
        assertEquals(4, screen.getCursor().row());
        assertEquals(24, screen.getCursor().col());
        assertFalse(keyboardLock.isLocked());
        assertEquals(Tn5250Stream.CMD_READ_MDT_FIELDS, parser.getPendingReadCommand());
    }

    @Test
    void answersQueryWithQueryReply() {
        byte[] wsf = {0x04, (byte) 0xF3, 0x00, 0x05, (byte) 0xD9, 0x70, 0x00};
        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, wsf));

        assertEquals(1, responses.size());
        byte[] reply = responses.get(0);
        int p = Tn5250Stream.GDS_HEADER_LENGTH;
        assertEquals(Tn5250Stream.GDS_HEADER_LENGTH + 61, reply.length);
        assertEquals(0x88, reply[p + 2] & 0xFF);
        assertEquals(0xD9, reply[p + 5] & 0xFF);
        assertEquals(0x70, reply[p + 6] & 0xFF);
        assertEquals("3179", EbcdicConverter.toString(reply, p + 30, 4, CodePage.EBCDIC_037));
    }

    @Test
    void saveAndRestoreScreenRoundTripsThroughHost() {
        ByteArrayOutputStream first = new ByteArrayOutputStream();
        first.writeBytes(new byte[] {0x04, 0x40, 0x04, 0x11, 0x00, 0x08, 0x11, 1, 1});
        first.writeBytes(ebcdic("MAIN"));
        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, first.toByteArray()));

        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_SAVE_SCREEN, 0, new byte[] {0x04, 0x02}));
        assertEquals(1, responses.size());
        byte[] token = java.util.Arrays.copyOfRange(responses.get(0), Tn5250Stream.GDS_HEADER_LENGTH,
            responses.get(0).length);
        assertArrayEquals(new byte[] {0x04, 0x12}, java.util.Arrays.copyOf(token, 2));

        ByteArrayOutputStream popup = new ByteArrayOutputStream();
        popup.writeBytes(new byte[] {0x04, 0x40, 0x04, 0x11, 0x00, 0x08, 0x11, 1, 1});
        popup.writeBytes(ebcdic("HELP"));
        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, popup.toByteArray()));
        assertEquals("HELP", buffer.snapshot(fieldMap.getFields()).getText(0, 0, 4));

        // The host returns exactly the bytes the terminal sent in its save response.
        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_RESTORE_SCREEN, 0, token));
        assertEquals("MAIN", buffer.snapshot(fieldMap.getFields()).getText(0, 0, 4));
    }

    private void writeErrorCode(String message) {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.writeBytes(new byte[] {0x04, 0x21});
        s.writeBytes(ebcdic(message));
        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, s.toByteArray()));
    }

    private String lastLine() {
        return buffer.snapshot(fieldMap.getFields()).getText(23, 0, 12);
    }

    @Test
    void clearingAnErrorMessageBringsTheLineBack() {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.writeBytes(new byte[] {0x04, 0x40, 0x04, 0x11, 0x00, 0x08, 0x11, 24, 1});
        s.writeBytes(ebcdic("F3=Exit"));
        parser.parseRecord(Tn5250Stream.wrapGds(Tn5250Stream.OPCODE_PUT_GET, 0, s.toByteArray()));

        writeErrorCode("Bad value");
        writeErrorCode("Also bad");
        assertEquals("Also bad    ", lastLine());

        assertTrue(parser.clearErrorMessage());
        assertEquals("F3=Exit     ", lastLine());
        assertFalse(parser.clearErrorMessage());
    }
}
