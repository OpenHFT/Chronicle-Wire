/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BinaryMarshallableStateTest extends WireTestCommon {
    @Test
    void callbackReaderRestoresStateIfLengthLookupStops() {
        checkLengthLookup(false);
    }

    @Test
    void strategyReaderRestoresStateIfLengthLookupStops() {
        checkLengthLookup(true);
    }

    private void checkLengthLookup(boolean useStrategy) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire wire = new BinaryWire(bytes);
            wire.getValueOut().marshallable(w -> w.write("desk").text("LDN"));
            RuntimeException stopped = new IllegalStateException("length lookup interrupted");
            BinaryWire.BinaryValueIn reader = wire.new BinaryValueIn() {
                @Override
                public long readLength() {
                    throw stopped;
                }
            };
            ValueInState outer = reader.stack.curr();
            RuntimeException thrown = assertThrows(RuntimeException.class, () -> {
                if (useStrategy)
                    reader.marshallable(new Object(), SerializationStrategies.MARSHALLABLE);
                else
                    reader.marshallable(w -> fail("reader ran before length was available"));
            });
            assertSame(stopped, thrown);
            assertSame(outer, reader.stack.curr());
            wire.getValueIn().marshallable(w -> assertEquals("LDN", w.read("desk").text()));
        } finally {
            bytes.releaseLast();
        }
    }
}
