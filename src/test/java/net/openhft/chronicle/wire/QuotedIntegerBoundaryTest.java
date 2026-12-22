/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QuotedIntegerBoundaryTest {
    private final Bytes<?> bytes = Bytes.allocateElasticOnHeap();
    private final Wire wire = WireType.TEXT.apply(bytes);

    @AfterEach
    void releaseBytes() {
        bytes.releaseLast();
    }

    @Test
    void quotedIntegerEndsAtItsClosingQuote() {
        for (char quote : new char[]{39, 34}) {
            bytes.clear().append("a: " + quote + "12" + quote + "\nb: 7\n");
            assertEquals(12, wire.read("a").int64());
            assertEquals(7, wire.read("b").int64());
        }
    }

    @Test
    void truncatedOrInterruptedIntegerHasNoClosingQuote() {
        for (char quote : new char[]{39, 34}) {
            for (String tail : new String[]{"", " ", "12", "12 ", "12x" + quote}) {
                bytes.clear().append("a: " + quote + tail);
                IORuntimeException error = assertThrows(IORuntimeException.class, () -> wire.read("a").int64(), tail);
                assertTrue(error.getMessage().contains("Expected closing " + quote + " after integer"));
            }
        }
    }
}
