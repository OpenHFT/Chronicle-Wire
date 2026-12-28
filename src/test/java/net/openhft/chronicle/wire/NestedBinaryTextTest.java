/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.nio.charset.StandardCharsets;
import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NestedBinaryTextTest {
    @Test
    void stringReadRetainsTheFollowingQuantity() {
        checkNestedValue(true, false);
        checkNestedValue(false, false);
    }

    @Test
    void builderReadRetainsTheFollowingQuantity() {
        checkNestedValue(true, true);
        checkNestedValue(false, true);
    }

    private static void checkNestedValue(boolean mapping, boolean builder) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire wire = new BinaryWire(bytes);
            long valueEnd;
            try (DocumentContext dc = wire.writingDocument()) {
                ValueOut out = dc.wire().write("value");
                if (mapping)
                    out.marshallable(w -> w.write("desk").text("Zürich"));
                else
                    out.sequence(v -> { v.int32(3); v.int32(5); });
                valueEnd = bytes.writePosition();
                dc.wire().write("quantity").int32(17);
            }
            try (DocumentContext dc = wire.writingDocument()) {
                dc.wire().write("ticket").int32(42);
            }
            try (DocumentContext dc = wire.readingDocument()) {
                ValueIn in = dc.wire().read("value");
                String rendered = builder ? in.textTo(new StringBuilder("old")).toString() : in.text();
                assertEquals(valueEnd, bytes.readPosition());
                assertEquals(17, dc.wire().read("quantity").int32());
                if (mapping) {
                    Bytes<?> text = Bytes.wrapForRead(rendered.getBytes(StandardCharsets.UTF_8));
                    try {
                        assertEquals("Zürich", new TextWire(text).read("desk").text());
                    } finally {
                        text.releaseLast();
                    }
                } else {
                    assertEquals("[3,5]", rendered.replaceAll("\\s+", ""));
                }
            }
            try (DocumentContext dc = wire.readingDocument()) {
                assertEquals(42, dc.wire().read("ticket").int32());
            }
        } finally {
            bytes.releaseLast();
        }
    }
}
