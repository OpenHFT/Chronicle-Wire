/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Control characters, such as those of a document header left in text, end an unquoted value.
 * Looking for a missing field must still reach the end of the input.
 */
public class TextControlCharacterReadTest extends WireTestCommon {
    private static final Duration LIMIT = Duration.ofSeconds(10);

    @Test
    public void missingFieldInJsonDocumentsWithBinaryHeaders() {
        for (boolean padding : new boolean[]{false, true}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = WireType.JSON_ONLY.apply(bytes);
                wire.usePadding(padding);
                for (int i = 0; i < 3; i++) {
                    String text = "v" + i;
                    wire.writeDocument(false, out -> out.write("m").text(text));
                }
                String value = assertTimeoutPreemptively(LIMIT, () -> {
                    bytes.singleThreadedCheckReset();
                    try (DocumentContext dc = wire.readingDocument()) {
                        return dc.wire().read("m").text();
                    } finally {
                        bytes.singleThreadedCheckReset();
                    }
                });
                assertNull(value);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void missingFieldAfterControlCharacters() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.JSON_ONLY}) {
            for (String control : new String[]{"\5", "\b\0\0\0", "\5\0\0\0"}) {
                for (String input : new String[]{
                        control + "k: 1",
                        control + "k: 1\n" + control + "z: 2\n",
                        "k: " + control,
                        "k: 1\n" + control + "z: " + control}) {
                    String value = assertTimeoutPreemptively(LIMIT, () -> {
                        Bytes<?> bytes = Bytes.from(input);
                        try {
                            return type.apply(bytes).read("m").text();
                        } finally {
                            bytes.releaseLast();
                        }
                    }, type + " " + Bytes.from(input).toHexString());
                    assertNull(type + " " + input, value);
                }
            }
        }
    }

    @Test
    public void ordinaryFieldsAreStillFoundOutOfOrder() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.JSON_ONLY}) {
            Bytes<?> bytes = Bytes.from("\"a\": 1, \"b\": [1, 2], \"c\": {\"d\": \"x\"}, \"e\": \"\", \"f\": 5");
            try {
                Wire wire = type.apply(bytes);
                assertEquals(5, wire.read("f").int32());
                assertEquals("", wire.read("e").text());
                assertEquals(1, wire.read("a").int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }
}
