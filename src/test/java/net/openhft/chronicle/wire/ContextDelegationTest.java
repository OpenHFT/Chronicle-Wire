/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.wire.internal.StringConsumerMarshallableOut;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ContextDelegationTest {
    @Test
    void holderRollsBackBeforeClose() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            DocumentContextHolder holder = new DocumentContextHolder();
            holder.documentContext(wire.writingDocument());
            wire.write("value").int32(7);
            holder.rollbackOnClose();
            holder.close();
            try (DocumentContext read = wire.readingDocument()) {
                assertFalse(read.isPresent());
            }
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void wrappedIncompleteContextRollsBack() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            DocumentContextHolder holder = new DocumentContextHolder();
            holder.documentContext(wire.writingDocument());
            WrappedDocumentContext wrapped = new WrappedDocumentContext(holder) {
                @Override public void reset() { dc().reset(); }
            };
            wire.write("value").int32(7);
            wrapped.rollbackIfNotComplete();
            wrapped.close();
            try (DocumentContext read = wire.readingDocument()) {
                assertFalse(read.isPresent());
            }
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void failedStringConsumerWriteLeavesTheNextDocumentIntact() {
        List<String> messages = new ArrayList<>();
        MarshallableOut out = new StringConsumerMarshallableOut(messages::add, WireType.TEXT);
        IllegalStateException failure = new IllegalStateException("writer failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> out.writeDocument(w -> {
            w.write("partial").int32(7);
            throw failure;
        })));
        assertTrue(messages.isEmpty());
        out.writeDocument(w -> w.write("next").int32(42));
        assertEquals(1, messages.size());
        Wire received = WireType.TEXT.apply(Bytes.from(messages.get(0)));
        try (DocumentContext document = received.readingDocument()) {
            assertTrue(document.isPresent());
            assertEquals(42, document.wire().read("next").int32());
            assertFalse(messages.get(0).contains("partial"));
        } finally {
            received.bytes().releaseLast();
        }
    }

    @Test
    void emptyHolderAcceptsBothRollbackRequests() {
        DocumentContextHolder holder = new DocumentContextHolder();
        holder.rollbackOnClose();
        holder.rollbackIfNotComplete();
        assertNull(holder.documentContext());
    }

    @Test
    void innerBinaryCloseKeepsTheDocumentIncomplete() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            try (DocumentContext outer = wire.writingDocument()) {
                try (DocumentContext inner = wire.writingDocument()) {
                    inner.wire().write("n").int32(17);
                }
                assertTrue(outer.isNotComplete());
            }
            try (DocumentContext read = wire.readingDocument()) {
                assertTrue(read.isPresent());
                assertEquals(17, read.wire().read("n").int32());
            }
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void sequenceRestoresTheLeafFlagWhenWriterThrows() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            ValueOut out = WireType.TEXT.apply(bytes).write("sequence");
            out.swapLeaf(false);
            assertThrows(IllegalStateException.class, () -> out.sequenceWithLength(0, 1,
                    (value, length, writer) -> { throw new IllegalStateException("writer"); }));
            assertFalse(out.swapLeaf(false));
        } finally {
            bytes.releaseLast();
        }
    }
}
