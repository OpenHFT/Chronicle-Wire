/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LiteralLineEndingsTest {
    @Test
    void literalLineBreaksAndBlankLinesSurviveFollowedByAField() {
        for (String end : new String[]{"\n", "\r\n", "\r"}) {
            String doc = String.join(end, "note: |", "  Monday", "", "  Tuesday", "qty: 17", "");
            Bytes<?> bytes = Bytes.from(doc);
            try {
                Wire wire = WireType.YAML_ONLY.apply(bytes);
                assertEquals("Monday\n\nTuesday\n", wire.read("note").text());
                assertEquals(17, wire.read("qty").int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void foldedLinesKeepTheirSpaces() {
        Bytes<?> bytes = Bytes.from("note: >\r\n  London\r\n  desk\r\nqty: 17\r\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(bytes);
            assertEquals("London desk", wire.read("note").text());
            assertEquals(17, wire.read("qty").int32());
        } finally {
            bytes.releaseLast();
        }
    }
}
