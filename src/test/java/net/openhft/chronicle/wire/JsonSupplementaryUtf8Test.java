/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

/**
 * Verifies RFC 8259 literal 4-byte UTF-8 emission and round-tripping for valid
 * supplementary Unicode characters in {@link JSONWire}, while preserving
 * <code>&#92;uXXXX</code> escaping for lone/unpaired surrogates and existing ASCII/BMP behaviour.
 */
public class JsonSupplementaryUtf8Test extends WireTestCommon {

    private static final String EMOJI = "\uD83D\uDE00";       // U+1F600 -> F0 9F 98 80
    private static final String CJK_EXT_B = "\uD840\uDC00";   // U+20000 -> F0 A0 80 80

    private static void assertUtf8RoundTrip(String key, String value, byte[] expectedBytes) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            new JSONWire(bytes).write(key).text(value);
            assertArrayEquals(expectedBytes, bytes.toByteArray());
            StringBuilder readKey = new StringBuilder();
            String readValue = new JSONWire(bytes).read(readKey).text();
            assertEquals(key, readKey.toString());
            assertEquals(value, readValue);
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void validSurrogatePairsEmitLiteral4ByteUtf8AndRoundTrip() {
        String value = "hi " + EMOJI + " " + CJK_EXT_B;
        byte[] expected = ("\"msg\":" + "\"" + value + "\"").getBytes(StandardCharsets.UTF_8);
        assertUtf8RoundTrip("msg", value, expected);

        // Verify exact 4-byte UTF-8 encoding for U+1F600 and U+20000 (not 6-byte CESU-8)
        Bytes<?> single = Bytes.allocateElasticOnHeap();
        try {
            new JSONWire(single).getValueOut().text(EMOJI);
            assertArrayEquals(new byte[]{'"', (byte) 0xF0, (byte) 0x9F, (byte) 0x98, (byte) 0x80, '"'},
                    single.toByteArray());
            assertEquals(EMOJI, new JSONWire(single).getValueIn().text());
        } finally {
            single.releaseLast();
        }

        Bytes<?> cjk = Bytes.allocateElasticOnHeap();
        try {
            new JSONWire(cjk).getValueOut().text(CJK_EXT_B);
            assertArrayEquals(new byte[]{'"', (byte) 0xF0, (byte) 0xA0, (byte) 0x80, (byte) 0x80, '"'},
                    cjk.toByteArray());
            assertEquals(CJK_EXT_B, new JSONWire(cjk).getValueIn().text());
        } finally {
            cjk.releaseLast();
        }
    }

    @Test
    public void supplementaryKeysAndMixedEscapesRoundTripCleanly() {
        String key = "k-" + EMOJI;
        String value = "caf\u00e9 " + CJK_EXT_B;
        byte[] expected = ("\"" + key + "\":\"" + value + "\"").getBytes(StandardCharsets.UTF_8);
        assertUtf8RoundTrip(key, value, expected);

        // String containing both JSON escapes (quote + newline) and a valid surrogate pair
        String mixed = "say \"hi\"\n" + EMOJI;
        byte[] expectedMixed = ("\"m\":\"say \\\"hi\\\"\\n" + EMOJI + "\"").getBytes(StandardCharsets.UTF_8);
        assertUtf8RoundTrip("m", mixed, expectedMixed);
    }

    @Test
    public void loneHighAndLowSurrogatesRemainUnicodeEscaped() {
        String loneHigh = "a\uD800b";
        assertUtf8RoundTrip("h", loneHigh, "\"h\":\"a\\uD800b\"".getBytes(StandardCharsets.UTF_8));

        String loneLow = "a\uDC00b";
        assertUtf8RoundTrip("l", loneLow, "\"l\":\"a\\uDC00b\"".getBytes(StandardCharsets.UTF_8));

        String trailingHigh = "end\uD83D";
        assertUtf8RoundTrip("t", trailingHigh, "\"t\":\"end\\uD83D\"".getBytes(StandardCharsets.UTF_8));

        // Lone high surrogate immediately followed by a valid surrogate pair
        String loneThenPair = "\uD83D" + EMOJI;
        byte[] expected = ("\"p\":\"\\uD83D" + EMOJI + "\"").getBytes(StandardCharsets.UTF_8);
        assertUtf8RoundTrip("p", loneThenPair, expected);
    }

    @Test
    public void existingAsciiBmpAndEightBitModeRemainIntact() {
        assertUtf8RoundTrip("ascii", "hello world", "\"ascii\":\"hello world\"".getBytes(StandardCharsets.UTF_8));
        assertUtf8RoundTrip("bmp", "caf\u00e9 \u65e5", "\"bmp\":\"caf\u00e9 \u65e5\"".getBytes(StandardCharsets.UTF_8));

        // Explicit 8-bit JSONWire still escapes non-ASCII and surrogates so 8-bit reads round-trip
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            String value = "caf\u00e9 " + EMOJI;
            new JSONWire(bytes, true).write("k").text(value);
            assertArrayEquals("\"k\":\"caf\\u00E9 \\uD83D\\uDE00\"".getBytes(StandardCharsets.UTF_8),
                    bytes.toByteArray());
            StringBuilder readKey = new StringBuilder();
            assertEquals(value, new JSONWire(bytes, true).read(readKey).text());
            assertEquals("k", readKey.toString());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void dtoWithSupplementaryFieldRoundTripsThroughJsonWire() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Payload sent = new Payload();
            sent.label = "ok-" + EMOJI + "-" + CJK_EXT_B;
            sent.count = 7;
            WireType.JSON_ONLY.apply(bytes).getValueOut().marshallable(sent);
            String rawUtf8 = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            assertEquals("{\"label\":\"ok-" + EMOJI + "-" + CJK_EXT_B + "\",\"count\":7}", rawUtf8);

            Payload received = new Payload();
            WireType.JSON_ONLY.apply(bytes).getValueIn().marshallable(received);
            assertEquals(sent.label, received.label);
            assertEquals(sent.count, received.count);
        } finally {
            bytes.releaseLast();
        }
    }

    static final class Payload extends SelfDescribingMarshallable {
        String label;
        int count;
    }
}
