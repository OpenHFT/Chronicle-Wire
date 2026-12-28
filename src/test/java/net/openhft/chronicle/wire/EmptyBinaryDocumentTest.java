/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.HexDumpBytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmptyBinaryDocumentTest {
    @Test
    void committedEmptyContextPrecedesNextRecord() {
        check(false, false);
    }

    @Test
    void committedEmptyCallbackPrecedesNextRecord() {
        check(true, false);
    }

    @Test
    void emptyMetadataRetainsItsHeader() {
        check(false, true);
        check(true, true);
    }

    @Test
    void aDiagnosticWriterAlsoEmitsReadableEmptyData() {
        HexDumpBytes diagnostic = new HexDumpBytes();
        try {
            Wire writer = WireType.BINARY.apply(diagnostic);
            try (DocumentContext empty = writer.writingDocument()) {
                assertSame(writer, empty.wire());
            }
            writer.writeDocument(false, w -> w.write("quantity").int32(17));
            Bytes<?> copy = Bytes.wrapForRead(diagnostic.toByteArray());
            try {
                readBoth(WireType.BINARY.apply(copy), false);
            } finally {
                copy.releaseLast();
            }
        } finally {
            diagnostic.releaseLast();
        }
    }

    private static void check(boolean callback, boolean metadata) {
        for (WireType type : new WireType[]{WireType.BINARY, WireType.FIELDLESS_BINARY}) {
            for (boolean aligned : new boolean[]{false, true}) {
                Bytes<?> bytes = Bytes.allocateElasticOnHeap();
                try {
                    Wire wire = type.apply(bytes);
                    wire.usePadding(aligned);
                    if (callback)
                        wire.writeDocument(metadata, out -> {});
                    else
                        try (DocumentContext empty = wire.writingDocument(metadata)) {
                            assertEquals(metadata, empty.isMetaData());
                        }
                    if (metadata)
                        assertEquals(Wires.META_DATA, bytes.readInt(0));
                    else
                        assertEquals(callback && aligned ? 4 : 1, bytes.readInt(0));
                    wire.writeDocument(false, w -> w.write("quantity").int32(17));
                    readBoth(wire, metadata);
                } finally {
                    bytes.releaseLast();
                }
            }
        }
    }

    private static void readBoth(Wire wire, boolean metadata) {
        try (DocumentContext first = wire.readingDocument()) {
            assertTrue(first.isPresent());
            assertEquals(metadata, first.isMetaData());
            wire.consumePadding();
            assertEquals(0, wire.bytes().readRemaining());
        }
        try (DocumentContext next = wire.readingDocument()) {
            assertTrue(next.isPresent());
            assertEquals(17, next.wire().read("quantity").int32());
        }
        try (DocumentContext end = wire.readingDocument()) {
            assertFalse(end.isPresent());
        }
    }
}
