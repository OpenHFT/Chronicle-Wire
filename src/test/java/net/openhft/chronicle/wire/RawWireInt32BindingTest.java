/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.ref.BinaryIntReference;
import net.openhft.chronicle.core.values.IntValue;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RawWireInt32BindingTest {
    @Test
    void reusesTheCallersFourByteReference() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        AtomicReference<IntValue> replacement = new AtomicReference<>();
        try (BinaryIntReference supplied = new BinaryIntReference()) {
            bytes.writeInt(5);
            bytes.writeInt(99);
            new RawWire(bytes).getValueIn().int32(supplied, replacement, AtomicReference::set);
            assertNull(replacement.get());
            assertEquals(5, supplied.getValue());
            supplied.setValue(7);
            assertEquals(7, bytes.readInt(0));
            assertEquals(99, bytes.readInt());
        } finally {
            if (replacement.get() != null)
                ((BinaryIntReference) replacement.get()).close();
            bytes.releaseLast();
        }
    }

    @Test
    void replacesAnEightByteReferenceAndReadsExactlyFourBytes() {
        try (BinaryIntReference wrongWidth = new BinaryIntReference() {
            @Override
            public long maxSize() {
                return Long.BYTES;
            }
        }) {
            checkReplacement(wrongWidth);
        }
    }

    @Test
    void replacesAMissingReference() {
        checkReplacement(null);
    }

    private static void checkReplacement(IntValue supplied) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        AtomicReference<IntValue> result = new AtomicReference<>();
        try {
            bytes.writeInt(7);
            bytes.writeInt(99);
            new RawWire(bytes).getValueIn().int32(supplied, result, AtomicReference::set);
            assertNotNull(result.get());
            assertNotSame(supplied, result.get());
            assertEquals(7, result.get().getValue());
            assertEquals(99, bytes.readInt());
        } finally {
            if (result.get() != null)
                ((BinaryIntReference) result.get()).close();
            bytes.releaseLast();
        }
    }
}
