package dev.santhoshle.term5250.core.codec;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.config.CodePage;

class EbcdicConverterTest {

    @Test
    void roundTripsAllPrintableAsciiForCp037() {
        for (char c = 0x20; c < 0x7F; c++) {
            byte encoded = EbcdicConverter.toEbcdic(c, CodePage.EBCDIC_037);
            char decoded = EbcdicConverter.toUnicode(encoded, CodePage.EBCDIC_037);
            assertEquals(c, decoded, "roundtrip mismatch for char 0x" + Integer.toHexString(c));
        }
    }

    @Test
    void knownByteValuesDecodeCorrectlyForCp037() {
        assertEquals(' ', EbcdicConverter.toUnicode((byte) 0x40, CodePage.EBCDIC_037));
        assertEquals('A', EbcdicConverter.toUnicode((byte) 0xC1, CodePage.EBCDIC_037));
        assertEquals('0', EbcdicConverter.toUnicode((byte) 0xF0, CodePage.EBCDIC_037));
        assertEquals('[', EbcdicConverter.toUnicode((byte) 0xBA, CodePage.EBCDIC_037));
        assertEquals(']', EbcdicConverter.toUnicode((byte) 0xBB, CodePage.EBCDIC_037));
    }

    @Test
    void knownByteValuesDecodeCorrectlyForCp500() {
        assertEquals('[', EbcdicConverter.toUnicode((byte) 0x4A, CodePage.EBCDIC_500));
        assertEquals(']', EbcdicConverter.toUnicode((byte) 0x5A, CodePage.EBCDIC_500));
        assertEquals('A', EbcdicConverter.toUnicode((byte) 0xC1, CodePage.EBCDIC_500));
    }

    @Test
    void knownByteValuesDecodeCorrectlyForCp273() {
        assertEquals('[', EbcdicConverter.toUnicode((byte) 0x63, CodePage.EBCDIC_273));
        assertEquals(']', EbcdicConverter.toUnicode((byte) 0xFC, CodePage.EBCDIC_273));
        assertEquals('A', EbcdicConverter.toUnicode((byte) 0xC1, CodePage.EBCDIC_273));
    }

    @Test
    void stringRoundTripsThroughToBytesAndToString() {
        String text = "HELLO 5250 WORLD 123";
        byte[] encoded = EbcdicConverter.toBytes(text, CodePage.EBCDIC_037);
        String decoded = EbcdicConverter.toString(encoded, 0, encoded.length, CodePage.EBCDIC_037);
        assertEquals(text, decoded);
    }
}
