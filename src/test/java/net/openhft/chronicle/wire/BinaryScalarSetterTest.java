/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.util.concurrent.atomic.AtomicReference;
import net.openhft.chronicle.bytes.Byteable;
import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.ref.BinaryIntReference;
import net.openhft.chronicle.bytes.ref.BinaryLongReference;
import net.openhft.chronicle.core.values.IntValue;
import net.openhft.chronicle.core.values.LongValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BinaryScalarSetterTest extends WireTestCommon {
    @Test
    void intSetterReceivesTheBoundField() {
        Bytes<?> bytes = Bytes.allocateElasticDirect();
        AtomicReference<IntValue> value = new AtomicReference<>();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.write("quantity").int32forBinding(17);
            wire.write("next").int32(3);
            wire.read("quantity").int32(null, value, (target, ref) -> {
                target.set(ref);
                assertNotNull(((Byteable) ref).bytesStore());
                assertEquals(17, ref.getValue());
            });
            assertEquals(3, wire.read("next").int32());
        } finally {
            if (value.get() != null)
                value.get().close();
            bytes.releaseLast();
        }
    }

    @Test
    void longSetterReceivesTheBoundField() {
        Bytes<?> bytes = Bytes.allocateElasticDirect();
        AtomicReference<LongValue> value = new AtomicReference<>();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.write("sequence").int64forBinding(314159L);
            wire.write("next").int32(3);
            wire.read("sequence").int64(null, value, (target, ref) -> {
                target.set(ref);
                assertNotNull(((Byteable) ref).bytesStore());
                assertEquals(314159L, ref.getValue());
            });
            assertEquals(3, wire.read("next").int32());
        } finally {
            if (value.get() != null)
                value.get().close();
            bytes.releaseLast();
        }
    }

    @Test
    void suppliedReferencesAreReusedWithoutCallingTheSetter() {
        Bytes<?> bytes = Bytes.allocateElasticDirect();
        try (BinaryIntReference quantity = new BinaryIntReference();
             BinaryLongReference sequence = new BinaryLongReference()) {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.write("quantity").int32forBinding(17);
            wire.write("sequence").int64forBinding(314159L);
            wire.read("quantity").int32(quantity, this, (t, ref) -> fail("unexpected replacement"));
            wire.read("sequence").int64(sequence, this, (t, ref) -> fail("unexpected replacement"));
            assertEquals(17, quantity.getValue());
            assertEquals(314159L, sequence.getValue());
        } finally {
            bytes.releaseLast();
        }
    }
}
