/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.onoes.ExceptionKey;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

/**
 * Verifies opt-in UTF-8 default behaviour for {@link RawWire} and {@link WireType#RAW}
 * controlled by {@link RawWire#UTF8_DEFAULT_PROPERTY}, while preserving 8-bit compatibility
 * by default.
 */
public class RawWireUtf8OptInTest extends WireTestCommon {

    private static final String UTF8_DEFAULT_PROPERTY = "wire.raw.utf8Default";

    private String previousValue;

    @Before
    public void saveProperty() {
        previousValue = System.getProperty(UTF8_DEFAULT_PROPERTY);
        System.clearProperty(UTF8_DEFAULT_PROPERTY);
    }

    @After
    public void restoreProperty() {
        if (previousValue == null)
            System.clearProperty(UTF8_DEFAULT_PROPERTY);
        else
            System.setProperty(UTF8_DEFAULT_PROPERTY, previousValue);
    }

    @Test
    public void defaultModePreservesEightBitEncodingAcrossConstructorsAndFactory() {
        assertEightBitMode(new RawWire());
        assertEightBitMode(new RawWire(Bytes.allocateElasticOnHeap()));
        assertEightBitMode(WireType.RAW.apply(Bytes.allocateElasticOnHeap()));

        for (String falseSpelling : new String[]{"false", "f", "no", "n", "0", "off", " FALSE ", "N"}) {
            System.setProperty(UTF8_DEFAULT_PROPERTY, falseSpelling);
            assertEightBitMode(new RawWire(Bytes.allocateElasticOnHeap()));
            assertEightBitMode(WireType.RAW.apply(Bytes.allocateElasticOnHeap()));
        }
    }

    private static void assertEightBitMode(Wire wire) {
        try {
            byte[] expected = {4, 'c', 'a', 'f', (byte) 0xe9};
            wire.getValueOut().text("caf\u00e9");
            assertArrayEquals(expected, wire.bytes().toByteArray());
            assertEquals("caf\u00e9", wire.getValueIn().text());
            wire.bytes().readPosition(0);
            assertEquals("caf\u00e9", wire.getValueIn().textTo(new StringBuilder()).toString());

            wire.bytes().clear();
            wire.getValueOut().object((Object) "caf\u00e9");
            assertArrayEquals(expected, wire.bytes().toByteArray());
            assertEquals("caf\u00e9", wire.getValueIn().object(String.class));
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    public void optInPropertyEnablesUtf8DefaultForBmpAndSupplementaryText() {
        for (String trueSpelling : new String[]{"true", "t", "yes", "y", "1", "on", " T ", "Y", ""}) {
            System.setProperty(UTF8_DEFAULT_PROPERTY, trueSpelling);
            assertUtf8Mode(new RawWire());
            assertUtf8Mode(new RawWire(Bytes.allocateElasticOnHeap()));
            assertUtf8Mode(WireType.RAW.apply(Bytes.allocateElasticOnHeap()));
        }
    }

    private static void assertUtf8Mode(Wire wire) {
        try {
            String bmp = "caf\u00e9\u65e5";
            byte[] expectedBmp = {8, 'c', 'a', 'f', (byte) 0xc3, (byte) 0xa9,
                    (byte) 0xe6, (byte) 0x97, (byte) 0xa5};
            wire.getValueOut().text(bmp);
            assertArrayEquals(expectedBmp, wire.bytes().toByteArray());
            assertEquals(bmp, wire.getValueIn().text());

            wire.bytes().clear();
            wire.getValueOut().object((Object) bmp);
            assertArrayEquals(expectedBmp, wire.bytes().toByteArray());
            assertEquals(bmp, wire.getValueIn().object(String.class));
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    public void optInRoundTripsFourByteSupplementaryUtf8AndLegacyGenericStrings() {
        System.setProperty(UTF8_DEFAULT_PROPERTY, "true");
        String text = "A\uD83D\uDE00\uD840\uDC00Z";
        byte[] standard = {10, 'A',
                (byte) 0xf0, (byte) 0x9f, (byte) 0x98, (byte) 0x80,
                (byte) 0xf0, (byte) 0xa0, (byte) 0x80, (byte) 0x80, 'Z'};
        byte[] legacyEmoji = {8, 'A',
                (byte) 0xed, (byte) 0xa0, (byte) 0xbd,
                (byte) 0xed, (byte) 0xb8, (byte) 0x80, 'Z'};

        for (Bytes<?> data : new Bytes<?>[]{Bytes.allocateElasticOnHeap(), Bytes.allocateElasticDirect()}) {
            Bytes<?> output = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = WireType.RAW.apply(data);
                wire.getValueOut().text(new StringBuilder(text));
                assertArrayEquals(standard, data.toByteArray());
                assertEquals(text, wire.getValueIn().text());

                data.readPosition(0);
                assertEquals(text, wire.getValueIn().textTo(new StringBuilder()).toString());

                data.readPosition(0);
                wire.getValueIn().textTo(output);
                assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), output.toByteArray());

                data.clear();
                wire.getValueOut().object((Object) text);
                assertArrayEquals(standard, data.toByteArray());
                assertEquals(text, wire.getValueIn().object(String.class));

                data.clear();
                wire.writeEventName(text);
                StringBuilder event = new StringBuilder();
                wire.readEventName(event);
                assertEquals(text, event.toString());

                data.clear();
                data.write(legacyEmoji);
                assertEquals("A\uD83D\uDE00Z", wire.getValueIn().object(String.class));
            } finally {
                output.releaseLast();
                data.releaseLast();
            }
        }
    }

    @Test
    public void optInReplacesUnpairedSurrogatesAndExplicitConstructorOverridesProperty() {
        System.setProperty(UTF8_DEFAULT_PROPERTY, "true");
        RawWire utf8Wire = new RawWire();
        try {
            String unpaired = "a\uD800b\uDC00";
            for (CharSequence cs : new CharSequence[]{unpaired, new StringBuilder(unpaired)}) {
                utf8Wire.bytes().clear();
                utf8Wire.getValueOut().text(cs);
                assertArrayEquals(new byte[]{4, 'a', '?', 'b', '?'}, utf8Wire.bytes().toByteArray());
                assertEquals("a?b?", utf8Wire.getValueIn().text());
            }
        } finally {
            utf8Wire.bytes().releaseLast();
        }

        // Explicit use8bit=true overrides the opt-in property
        assertEightBitMode(new RawWire(Bytes.allocateElasticOnHeap(), true));

        // Explicit use8bit=false works even when property is unset/false
        System.setProperty(UTF8_DEFAULT_PROPERTY, "false");
        assertUtf8Mode(new RawWire(Bytes.allocateElasticOnHeap(), false));
    }

    @Test
    public void invalidPropertyLogsWarningOncePerDistinctValueAndFallsBackToEightBitDefault() {
        Map<ExceptionKey, Integer> recorded = Jvm.recordExceptions();
        try {
            System.setProperty(UTF8_DEFAULT_PROPERTY, "maybe");
            assertEightBitMode(new RawWire(Bytes.allocateElasticOnHeap()));
            assertEightBitMode(new RawWire(Bytes.allocateElasticOnHeap()));
            assertEightBitMode(WireType.RAW.apply(Bytes.allocateElasticOnHeap()));
            assertEquals(1, countWarnings(recorded, "Invalid boolean value 'maybe' for system property " + UTF8_DEFAULT_PROPERTY));

            System.setProperty(UTF8_DEFAULT_PROPERTY, "definitely-not");
            assertEightBitMode(new RawWire(Bytes.allocateElasticOnHeap()));
            assertEightBitMode(new RawWire(Bytes.allocateElasticOnHeap()));
            assertEquals(1, countWarnings(recorded, "Invalid boolean value 'definitely-not' for system property " + UTF8_DEFAULT_PROPERTY));
            assertEquals(1, countWarnings(recorded, "Invalid boolean value 'maybe' for system property " + UTF8_DEFAULT_PROPERTY));
        } finally {
            Jvm.resetExceptionHandlers();
        }
    }

    private static int countWarnings(Map<ExceptionKey, Integer> recorded, String snippet) {
        int total = 0;
        for (Map.Entry<ExceptionKey, Integer> entry : recorded.entrySet()) {
            String message = entry.getKey().message;
            if (message != null && message.contains(snippet))
                total += entry.getValue();
        }
        return total;
    }
}
