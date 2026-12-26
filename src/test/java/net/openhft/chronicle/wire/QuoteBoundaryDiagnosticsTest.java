/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QuoteBoundaryDiagnosticsTest {
    @Test
    void namedAndEventKeyReadsIdentifyTheOpeningQuote() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.JSON}) {
            for (boolean event : new boolean[]{false, true}) {
                Bytes<?> input = Bytes.from("  \"private-key");
                try {
                    Wire wire = type.apply(input);
                    IORuntimeException e;
                    if (event) {
                        e = assertThrows(IORuntimeException.class, () -> wire.readEvent(String.class));
                    } else {
                        StringBuilder name = new StringBuilder();
                        e = assertThrows(IORuntimeException.class, () -> wire.read(name));
                    }
                    assertEquals("Unterminated \" quoted string starting at 2", e.getMessage());
                } finally {
                    input.releaseLast();
                }
            }
        }
    }

    @Test
    void yamlEscapedFinalQuoteAndTrailingBackslashReportOnlyTheOffset() {
        for (String text : new String[]{"s: \"secret\\\"", "s: \"secret\\"}) {
            Bytes<?> input = Bytes.from(text);
            try {
                Wire wire = WireType.YAML_ONLY.apply(input);
                IORuntimeException e = assertThrows(IORuntimeException.class, () -> readFieldText(wire, "s"));
                assertEquals("Unterminated \" quoted string starting at 3", e.getMessage());
            } finally {
                input.releaseLast();
            }
        }
    }

    private static String readFieldText(Wire wire, String key) {
        return wire.read(key).text();
    }

    @Test
    void eightBitTextAndNulReportTheOpeningQuote() {
        for (boolean eightBit : new boolean[]{false, true}) {
            for (String text : new String[]{"s: 'secret\\'", "s: 'secret\0suffix'"}) {
                Bytes<?> input = Bytes.from(text);
                try {
                    Wire wire = new TextWire(input, eightBit);
                    ValueIn valueIn = wire.read("s");
                    IORuntimeException e = assertThrows(IORuntimeException.class, valueIn::text);
                    assertEquals("Unterminated ' quoted string starting at 3", e.getMessage());
                } finally {
                    input.releaseLast();
                }
            }
        }
    }

    @Test
    void jsonSingleQuotedValuesRequireTheirClosingQuote() {
        Bytes<?> data = Bytes.from("\"s\": 'private-value");
        try {
            Wire wire = WireType.JSON.apply(data);
            ValueIn valueIn = wire.read("s");
            IORuntimeException e = assertThrows(IORuntimeException.class, valueIn::text);
            assertEquals("Unterminated ' quoted string starting at 5", e.getMessage());
        } finally {
            data.releaseLast();
        }
    }

    @Test
    void incompleteUtf8WithAClosingQuoteKeepsItsEncodingError() {
        Bytes<?> data = Bytes.wrapForRead(new byte[]{'s', ':', ' ', '"', (byte) 0xe2, (byte) 0x82, '"'});
        try {
            assertThrows(net.openhft.chronicle.bytes.UTFDataFormatRuntimeException.class,
                    () -> WireType.TEXT.apply(data).read("s").text());
        } finally {
            data.releaseLast();
        }
    }
}
