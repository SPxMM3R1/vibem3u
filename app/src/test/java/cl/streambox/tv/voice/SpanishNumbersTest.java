package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SpanishNumbersTest {
    @Test
    public void parsesUnitsTeensAndTwenties() {
        assertEquals(0, SpanishNumbers.parse("cero"));
        assertEquals(1, SpanishNumbers.parse("uno"));
        assertEquals(1, SpanishNumbers.parse("un"));
        assertEquals(2, SpanishNumbers.parse("dos"));
        assertEquals(9, SpanishNumbers.parse("nueve"));
        assertEquals(10, SpanishNumbers.parse("diez"));
        assertEquals(11, SpanishNumbers.parse("once"));
        assertEquals(15, SpanishNumbers.parse("quince"));
        assertEquals(16, SpanishNumbers.parse("dieciséis"));
        assertEquals(19, SpanishNumbers.parse("diecinueve"));
        assertEquals(20, SpanishNumbers.parse("veinte"));
        assertEquals(21, SpanishNumbers.parse("veintiuno"));
        assertEquals(21, SpanishNumbers.parse("veintiún"));
        assertEquals(22, SpanishNumbers.parse("veintidós"));
        assertEquals(23, SpanishNumbers.parse("veintitrés"));
        assertEquals(26, SpanishNumbers.parse("veintiséis"));
        assertEquals(29, SpanishNumbers.parse("veintinueve"));
    }

    @Test
    public void parsesTensAndHundreds() {
        assertEquals(30, SpanishNumbers.parse("treinta"));
        assertEquals(35, SpanishNumbers.parse("treinta y cinco"));
        assertEquals(45, SpanishNumbers.parse("cuarenta y cinco"));
        assertEquals(99, SpanishNumbers.parse("noventa y nueve"));
        assertEquals(100, SpanishNumbers.parse("cien"));
        assertEquals(100, SpanishNumbers.parse("ciento"));
        assertEquals(101, SpanishNumbers.parse("ciento uno"));
        assertEquals(104, SpanishNumbers.parse("ciento cuatro"));
        assertEquals(110, SpanishNumbers.parse("ciento diez"));
        assertEquals(120, SpanishNumbers.parse("ciento veinte"));
        assertEquals(121, SpanishNumbers.parse("ciento veintiuno"));
        assertEquals(135, SpanishNumbers.parse("ciento treinta y cinco"));
        assertEquals(200, SpanishNumbers.parse("doscientos"));
        assertEquals(235, SpanishNumbers.parse("doscientos treinta y cinco"));
        assertEquals(500, SpanishNumbers.parse("quinientos"));
        assertEquals(700, SpanishNumbers.parse("setecientos"));
        assertEquals(999, SpanishNumbers.parse("novecientos noventa y nueve"));
    }

    @Test
    public void parsesDigitSequences() {
        assertEquals(104, SpanishNumbers.parse("104"));
        assertEquals(104, SpanishNumbers.parse("1 0 4"));
        assertEquals(104, SpanishNumbers.parse("uno cero cuatro"));
        assertEquals(5, SpanishNumbers.parse("cero cero cinco"));
        assertEquals(0, SpanishNumbers.parse("cero"));
        assertEquals(1, SpanishNumbers.parse("un"));
        assertEquals(12, SpanishNumbers.parse("uno dos"));
        assertEquals(123, SpanishNumbers.parse("uno dos tres"));
        assertEquals(999, SpanishNumbers.parse("9 9 9"));
    }

    @Test
    public void toleratesCommonAsrVariants() {
        assertEquals(22, SpanishNumbers.parse("veintidos"));
        assertEquals(16, SpanishNumbers.parse("dieciseis"));
        assertEquals(22, SpanishNumbers.parse("veinte y dos"));
        assertEquals(35, SpanishNumbers.parse("treinta cinco"));
        assertEquals(104, SpanishNumbers.parse("cien cuatro"));
        assertEquals(104, SpanishNumbers.parse("ciento y cuatro"));
        assertEquals(200, SpanishNumbers.parse("dos cientos"));
        assertEquals(500, SpanishNumbers.parse("cinco cientos"));
        assertEquals(22, SpanishNumbers.parse("veinti dos"));
        assertEquals(16, SpanishNumbers.parse("diez y seis"));
        assertEquals(16, SpanishNumbers.parse("dieci seis"));
        assertEquals(104, SpanishNumbers.parse("un cientos cuatro"));
    }

    @Test
    public void ignoresCaseAccentsAndPunctuation() {
        assertEquals(22, SpanishNumbers.parse("VEINTIDÓS"));
        assertEquals(104, SpanishNumbers.parse("¡Ciento cuatro!"));
        assertEquals(104, SpanishNumbers.parse("  ciento   cuatro  "));
        assertEquals(104, SpanishNumbers.parse("¿104?"));
    }

    @Test
    public void rejectsOutOfRangeAndNonNumbers() {
        assertEquals(-1, SpanishNumbers.parse(null));
        assertEquals(-1, SpanishNumbers.parse(""));
        assertEquals(-1, SpanishNumbers.parse("   "));
        assertEquals(-1, SpanishNumbers.parse("mil"));
        assertEquals(-1, SpanishNumbers.parse("1000"));
        assertEquals(-1, SpanishNumbers.parse("9999"));
        assertEquals(-1, SpanishNumbers.parse("-3"));
        assertEquals(-1, SpanishNumbers.parse("canal 5"));
        assertEquals(-1, SpanishNumbers.parse("104 hd"));
        assertEquals(-1, SpanishNumbers.parse("abc"));
        assertEquals(-1, SpanishNumbers.parse("ciento ciento"));
        assertEquals(-1, SpanishNumbers.parse("veinte treinta"));
        assertEquals(-1, SpanishNumbers.parse("treinta y"));
        assertEquals(-1, SpanishNumbers.parse("cien y"));
        assertEquals(-1, SpanishNumbers.parse("veintidós cinco"));
        assertEquals(-1, SpanishNumbers.parse("veinte cero"));
    }

    @Test
    public void isNumberMatchesParse() {
        assertTrue(SpanishNumbers.isNumber("ciento cuatro"));
        assertTrue(SpanishNumbers.isNumber("0"));
        assertTrue(SpanishNumbers.isNumber("999"));
        assertFalse(SpanishNumbers.isNumber("mil"));
        assertFalse(SpanishNumbers.isNumber("1000"));
        assertFalse(SpanishNumbers.isNumber("canal 5"));
        assertFalse(SpanishNumbers.isNumber(null));
    }
}
