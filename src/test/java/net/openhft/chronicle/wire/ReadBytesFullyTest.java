/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.BufferOverflowException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MarshallableIn#readBytesFully(Bytes)} must not silently drop the tail of a document
 * when the destination has less write space than the document holds.
 */
class ReadBytesFullyTest extends WireTestCommon {

    private static final String FIRST = "0123456789ABCDEFGHIJ-first-message"; // 34 bytes

    private static Wire wireWith(String... messages) {
        Wire wire = WireType.BINARY_LIGHT.apply(Bytes.allocateElasticOnHeap());
        for (String message : messages) {
            try (DocumentContext dc = wire.writingDocument()) {
                dc.wire().bytes().append(message);
            }
        }
        return wire;
    }

    @Test
    void fixedDestinationTooSmallThrowsAndLeavesDocumentUnread() {
        Wire wire = wireWith(FIRST, "second");
        Bytes<?> fixed = Bytes.allocateDirect(10);
        Bytes<?> big = Bytes.allocateElasticOnHeap();
        try {
            assertThrows(BufferOverflowException.class, () -> wire.readBytesFully(fixed));
            assertEquals(0, fixed.readRemaining(), "nothing copied on overflow");

            assertTrue(wire.readBytesFully(big));
            assertEquals(FIRST, big.toString(), "the document is still available after the overflow");
            big.clear();
            assertTrue(wire.readBytesFully(big));
            assertEquals("second", big.toString());
            assertFalse(wire.readBytesFully(big));
        } finally {
            big.releaseLast();
            fixed.releaseLast();
            wire.bytes().releaseLast();
        }
    }

    @Test
    void partlyFullDestinationUsesWriteRemaining() {
        Wire wire = wireWith("third-message"); // 13 bytes
        Bytes<?> partly = Bytes.allocateDirect(10);
        try {
            partly.append("XXXXXX"); // writeRemaining 4
            assertThrows(BufferOverflowException.class, () -> wire.readBytesFully(partly));
            assertEquals("XXXXXX", partly.toString(), "destination unchanged on overflow");
        } finally {
            partly.releaseLast();
            wire.bytes().releaseLast();
        }
    }

    @Test
    void exactFitAndElasticDestinationsReadWholeDocument() {
        Wire wire = wireWith("0123456789", FIRST);
        Bytes<?> fixed = Bytes.allocateDirect(10);
        Bytes<?> elastic = Bytes.allocateElasticDirect(4);
        try {
            assertTrue(wire.readBytesFully(fixed));
            assertEquals("0123456789", fixed.toString());
            assertTrue(wire.readBytesFully(elastic));
            assertEquals(FIRST, elastic.toString());
        } finally {
            fixed.releaseLast();
            elastic.releaseLast();
            wire.bytes().releaseLast();
        }
    }

    @Test
    void contextWithoutRollbackConsumesTheShortRead() {
        Wire wire = wireWith(FIRST, "second");
        MarshallableIn input = () -> new ForwardOnlyContext(wire.readingDocument());
        Bytes<?> dest = Bytes.allocateDirect(8);
        try {
            assertThrows(BufferOverflowException.class, () -> input.readBytesFully(dest));
            assertEquals(0, dest.writePosition());
            assertTrue(input.readBytesFully(dest));
            assertEquals("second", dest.toString());
        } finally {
            dest.releaseLast();
            wire.bytes().releaseLast();
        }
    }

    private static final class ForwardOnlyContext implements DocumentContext {
        private final DocumentContext delegate;

        ForwardOnlyContext(DocumentContext delegate) {
            this.delegate = delegate;
        }

        @Override public boolean isPresent() { return delegate.isPresent(); }
        @Override public boolean isMetaData() { return delegate.isMetaData(); }
        @Override public boolean isNotComplete() { return delegate.isNotComplete(); }
        @Override public Wire wire() { return delegate.wire(); }
        @Override public int sourceId() { return delegate.sourceId(); }
        @Override public long index() { return delegate.index(); }
        @Override public void close() { delegate.close(); }
        @Override public void reset() { delegate.reset(); }
    }

    @ParameterizedTest
    @ValueSource(strings = {"padded-binary", "text", "yaml"})
    void retryReturnsTheSameFramedBytes(String format) {
        Bytes<?> source = Bytes.allocateElasticOnHeap();
        Bytes<?> small = Bytes.allocateDirect(2);
        Bytes<?> result = Bytes.allocateElasticOnHeap();
        try {
            Wire wire;
            if (format.equals("text"))
                wire = new TextWire(source).useTextDocuments();
            else if (format.equals("yaml"))
                wire = new YamlWire(source).useTextDocuments();
            else {
                wire = WireType.BINARY.apply(source);
                wire.usePadding(true);
            }
            for (String text : new String[]{"first record", "following record"})
                try (DocumentContext dc = wire.writingDocument()) {
                    dc.wire().bytes().append(text);
                }
            String suffix = format.equals("padded-binary") ? "" : "\n";
            byte[] expectedFirst = ("first record" + suffix).getBytes(StandardCharsets.US_ASCII);
            byte[] expectedSecond = ("following record" + suffix).getBytes(StandardCharsets.US_ASCII);
            small.append('!');
            assertThrows(BufferOverflowException.class, () -> wire.readBytesFully(small));
            assertEquals("!", small.toString());
            assertTrue(wire.readBytesFully(result));
            assertArrayEquals(expectedFirst, result.toByteArray());
            result.clear();
            assertTrue(wire.readBytesFully(result));
            assertArrayEquals(expectedSecond, result.toByteArray());
            assertFalse(wire.readBytesFully(result));
        } finally {
            small.releaseLast();
            result.releaseLast();
            source.releaseLast();
        }
    }
}
