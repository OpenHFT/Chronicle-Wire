/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.Arrays;
import java.util.Collection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * A <code>&#92;x</code>, <code>&#92;u</code> or <code>&#92;U</code> escape must be followed by
 * ASCII hexadecimal digits, or the text is rejected.
 */
@RunWith(Parameterized.class)
public class InvalidEscapeTest extends WireTestCommon {

    private static final String BS = "\\";

    private final WireType wireType;

    public InvalidEscapeTest(WireType wireType) {
        this.wireType = wireType;
    }

    @Parameterized.Parameters(name = "{0}")
    public static Collection<Object[]> data() {
        return Arrays.asList(
                new Object[]{WireType.TEXT},
                new Object[]{WireType.YAML_ONLY},
                new Object[]{WireType.JSON}
        );
    }

    private String read(String quotedBody) {
        String doc = wireType == WireType.JSON
                ? "\"s\": \"" + quotedBody + "\""
                : "s: \"" + quotedBody + "\"\n";
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            bytes.appendUtf8(doc);
            return wireType.apply(bytes).read("s").text();
        } finally {
            bytes.releaseLast();
        }
    }

    private void assertInvalid(String quotedBody) {
        try {
            String text = read(quotedBody);
            fail("Expected IORuntimeException for " + quotedBody + " but got '" + text + "'");
        } catch (IORuntimeException expected) {
            if (!expected.getMessage().startsWith("Invalid escape"))
                throw expected;
        }
    }

    @Test
    public void validEscapesAreDecoded() {
        assertEquals("aAb", read("a" + BS + "u0041b"));
        assertEquals("caf\u00e9", read("caf" + BS + "u00e9"));
        assertEquals("caf\u00e9", read("caf" + BS + "u00E9"));
        assertEquals("aAb", read("a" + BS + "x41b"));
        assertEquals("a\u20acb", read("a" + BS + "u20ACb"));
    }

    @Test
    public void lettersBeyondFAreRejected() {
        assertInvalid("a" + BS + "uZZZZb");
        assertInvalid("a" + BS + "u00G1b");
        assertInvalid("a" + BS + "xG1b");
    }

    @Test
    public void nonDigitsAreRejected() {
        assertInvalid("a" + BS + "u----b");
        assertInvalid("a" + BS + "u00 1b");
    }

    @Test
    public void nonAsciiDigitsAreRejected() {
        // ARABIC-INDIC DIGIT ONE, FULLWIDTH DIGIT ONE and ROMAN NUMERAL TWELVE all have a numeric value
        assertInvalid("a" + BS + "u004\u0661b");
        assertInvalid("a" + BS + "u004\uff11b");
        assertInvalid("a" + BS + "u00\u216bb");
    }

    @Test
    public void truncatedEscapesAreRejected() {
        assertInvalid("a" + BS + "u12");
        assertInvalid("a" + BS + "x4");
    }

    @Test
    public void eightDigitEscapesAreDecoded() {
        // YAML 1.2 \UXXXXXXXX: supplementary code points become a surrogate pair
        assertEquals("a\ud83d\ude00b", read("a" + BS + "U0001F600b"));
        assertEquals("a\ud83d\ude00b", read("a" + BS + "U0001f600b"));
        assertEquals("aAb", read("a" + BS + "U00000041b"));
        assertEquals("caf\u00e9", read("caf" + BS + "U000000e9"));
        assertEquals("\udbff\udfff", read(BS + "U0010FFFF"));
        assertEquals("x\ud83d\ude00\ud83d\ude01y", read("x" + BS + "U0001F600" + BS + "U0001F601y"));
    }

    @Test
    public void invalidEightDigitEscapesAreRejected() {
        assertInvalid("a" + BS + "U0001F60Gb");
        assertInvalid("a" + BS + "U0001F6\u06610b");
        assertInvalid("a" + BS + "U00110000b");
        assertInvalid("a" + BS + "UFFFFFFFFb");
        assertInvalid("a" + BS + "U0001F6");
    }
}
