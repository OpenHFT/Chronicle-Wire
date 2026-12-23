/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BinaryTextPaddingTest extends WireTestCommon {
    private static class CountingWire extends BinaryWire {
        int textCalls;

        CountingWire(Bytes<?> bytes) {
            super(bytes);
        }

        @Override
        <T extends Appendable & CharSequence> T readText(int code, @NotNull T destination) {
            textCalls++;
            return super.readText(code, destination);
        }
    }

    @Test
    void mixedPaddingIsConsumedBeforeOneValueDispatch() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            CountingWire wire = new CountingWire(bytes);
            wire.addPadding(1);
            wire.addPadding(8);
            wire.addPadding(2);
            wire.getValueOut().text("LDN");
            wire.getValueOut().int32(17);
            StringBuilder result = new StringBuilder();
            wire.getValueIn().textTo(result);
            assertEquals("LDN", result.toString());
            assertTrue(wire.textCalls <= 2, "text dispatches: " + wire.textCalls);
            assertEquals(17, wire.getValueIn().int32());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void unpaddedTextDispatchesOnce() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        Bytes<?> text = Bytes.allocateElasticOnHeap();
        try {
            CountingWire wire = new CountingWire(bytes);
            wire.getValueOut().text("LON");
            wire.getValueIn().textTo(text);
            assertEquals("LON", text.toString());
            assertEquals(1, wire.textCalls);
            assertEquals(0, bytes.readRemaining());
        } finally {
            text.releaseLast();
            bytes.releaseLast();
        }
    }
}
