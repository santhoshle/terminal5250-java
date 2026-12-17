package dev.santhoshle.term5250.core.codec;

import dev.santhoshle.term5250.core.config.CodePage;

/**
 * Converts bytes between an EBCDIC {@link CodePage} and Unicode.
 */
public final class EbcdicConverter {

    private EbcdicConverter() {
    }

    public static char toUnicode(byte ebcdic, CodePage codePage) {
        return codePage.decode(ebcdic);
    }

    public static byte toEbcdic(char unicode, CodePage codePage) {
        return codePage.encode(unicode);
    }

    public static String toString(byte[] ebcdic, int offset, int length, CodePage codePage) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(codePage.decode(ebcdic[offset + i]));
        }
        return sb.toString();
    }

    public static byte[] toBytes(String unicode, CodePage codePage) {
        byte[] result = new byte[unicode.length()];
        for (int i = 0; i < unicode.length(); i++) {
            result[i] = codePage.encode(unicode.charAt(i));
        }
        return result;
    }
}
