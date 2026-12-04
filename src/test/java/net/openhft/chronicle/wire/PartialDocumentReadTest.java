/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartialDocumentReadTest extends WireTestCommon {
    @Test
    void existingReaderConsumesOneRecordWhenItsDestinationIsSmaller() {
        Bytes<?> source = Bytes.allocateElasticOnHeap();
        Bytes<?> dest = Bytes.allocateDirect(3);
        try {
            Wire wire = WireType.BINARY_LIGHT.apply(source);
            for (String message : new String[]{"abcdef", "skip", "xyz"}) {
                try (DocumentContext dc = wire.writingDocument()) {
                    dc.wire().bytes().append(message);
                }
            }
            dest.append('!');
            assertTrue(wire.readBytes(dest));
            assertEquals("!ab", dest.toString());
            assertTrue(wire.readBytes(dest));
            assertEquals("!ab", dest.toString());
            dest.clear();
            assertTrue(wire.readBytes(dest));
            assertEquals("xyz", dest.toString());
            assertFalse(wire.readBytes(dest));
            assertEquals("xyz", dest.toString());
        } finally {
            dest.releaseLast();
            source.releaseLast();
        }
    }
}
