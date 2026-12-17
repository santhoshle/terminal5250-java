package dev.santhoshle.term5250.core.protocol;

/**
 * Framing helpers and constants for the TN5250 record layer (RFC 1205 / RFC 2877). Each
 * record carries a General Data Stream (GDS) header:
 * <pre>
 *   [0-1] logical record length (big-endian, includes the header itself)
 *   [2-3] record type, always {@link #GDS_TYPE}
 *   [4-5] reserved (0x0000)
 *   [6]   variable header length (0x04)
 *   [7]   flag byte (ERR / ATN / SRQ / HLP bits)
 *   [8]   reserved
 *   [9]   opcode
 * </pre>
 * The 5250 data stream that follows is a sequence of commands, each introduced by the
 * {@link #ESC} byte.
 */
public final class Tn5250Stream {

    private Tn5250Stream() {
    }

    public static final int GDS_TYPE = 0x12A0;
    public static final int GDS_HEADER_LENGTH = 10;
    private static final int VARIABLE_HEADER_LENGTH = 0x04;

    public static final int OPCODE_NO_OP = 0x00;
    public static final int OPCODE_INVITE = 0x01;
    public static final int OPCODE_OUTPUT_ONLY = 0x02;
    public static final int OPCODE_PUT_GET = 0x03;
    public static final int OPCODE_SAVE_SCREEN = 0x04;
    public static final int OPCODE_RESTORE_SCREEN = 0x05;
    public static final int OPCODE_READ_IMMEDIATE = 0x06;
    public static final int OPCODE_READ_SCREEN = 0x08;
    public static final int OPCODE_CANCEL_INVITE = 0x0A;
    public static final int OPCODE_TURN_ON_MSG_LIGHT = 0x0B;
    public static final int OPCODE_TURN_OFF_MSG_LIGHT = 0x0C;
    public static final int OPCODE_PRINT = 0x0F;

    public static final int FLAG_ERROR = 0x80;
    public static final int FLAG_ATTENTION = 0x40;
    public static final int FLAG_SYS_REQ = 0x04;
    public static final int FLAG_HELP_IN_ERROR = 0x01;

    /** Escape byte that introduces every 5250 command. */
    public static final int ESC = 0x04;

    public static final int CMD_CLEAR_UNIT = 0x40;
    public static final int CMD_CLEAR_UNIT_ALTERNATE = 0x20;
    public static final int CMD_CLEAR_FORMAT_TABLE = 0x50;
    public static final int CMD_WRITE_TO_DISPLAY = 0x11;
    public static final int CMD_WRITE_ERROR_CODE = 0x21;
    public static final int CMD_WRITE_ERROR_CODE_TO_WINDOW = 0x22;
    public static final int CMD_READ_INPUT_FIELDS = 0x42;
    public static final int CMD_READ_MDT_FIELDS = 0x52;
    public static final int CMD_READ_MDT_FIELDS_ALT = 0x82;
    public static final int CMD_READ_SCREEN = 0x62;
    public static final int CMD_READ_IMMEDIATE = 0x72;
    public static final int CMD_READ_MDT_IMMEDIATE_ALT = 0x83;
    public static final int CMD_SAVE_SCREEN = 0x02;
    public static final int CMD_RESTORE_SCREEN = 0x12;
    public static final int CMD_ROLL = 0x23;
    public static final int CMD_WRITE_STRUCTURED_FIELD = 0xF3;

    public record GdsHeader(int length, int type, int flag, int opcode, int payloadOffset) {
    }

    public static GdsHeader parseHeader(byte[] record) {
        if (record.length < GDS_HEADER_LENGTH) {
            throw new IllegalArgumentException("GDS record too short: " + record.length + " bytes");
        }
        int length = ((record[0] & 0xFF) << 8) | (record[1] & 0xFF);
        int type = ((record[2] & 0xFF) << 8) | (record[3] & 0xFF);
        int variableLength = record[6] & 0xFF;
        int payloadOffset = 6 + variableLength;
        if (variableLength < 4 || payloadOffset > record.length) {
            throw new IllegalArgumentException("Bad GDS variable header length " + variableLength);
        }
        int flag = record[7] & 0xFF;
        int opcode = record[payloadOffset - 1] & 0xFF;
        return new GdsHeader(length, type, flag, opcode, payloadOffset);
    }

    public static byte[] wrapGds(int opcode, int flag, byte[] payload) {
        int total = GDS_HEADER_LENGTH + payload.length;
        byte[] out = new byte[total];
        out[0] = (byte) ((total >> 8) & 0xFF);
        out[1] = (byte) (total & 0xFF);
        out[2] = (byte) ((GDS_TYPE >> 8) & 0xFF);
        out[3] = (byte) (GDS_TYPE & 0xFF);
        out[4] = 0;
        out[5] = 0;
        out[6] = VARIABLE_HEADER_LENGTH;
        out[7] = (byte) (flag & 0xFF);
        out[8] = 0;
        out[9] = (byte) (opcode & 0xFF);
        System.arraycopy(payload, 0, out, GDS_HEADER_LENGTH, payload.length);
        return out;
    }
}
