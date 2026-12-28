/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReadAnyEmptyContractTest extends WireTestCommon {
    @Test
    void inspectionAndPollingAnEmptyBufferLeaveDetectionAvailable() {
        Bytes<?> input = Bytes.allocateElasticOnHeap();
        try {
            ReadAnyWire reader = new ReadAnyWire(input);
            assertNull(reader.underlyingWire());
            assertThrows(IllegalStateException.class, () -> reader.getValueIn().int64());
            try (DocumentContext document = reader.readingDocument()) {
                assertFalse(document.isPresent());
            }
            try (DocumentContext document = reader.readingDocument(0)) {
                assertFalse(document.isPresent());
            }
            assertNull(reader.underlyingWire());
            assertEquals(0, input.readPosition());
            WireType.TEXT.apply(input).write("desk").text("LDN");
            assertNotNull(reader.underlyingWire());
            assertEquals("LDN", reader.read("desk").text());
        } finally {
            input.releaseLast();
        }
    }
}
