/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.BytesStore;
import net.openhft.chronicle.bytes.VanillaBytes;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class WireWriteWindowAndParserBoundsTest extends WireTestCommon {

    @Test
    public void binaryWireForWriteRejectsNegativeAndOverflowingWindow() {
        Bytes<byte[]> backing = Bytes.allocateElasticOnHeap(64);
        BinaryWire valid = Wires.binaryWireForWrite(backing, 4L, 12L);
        assertEquals(16L, valid.bytes().writeLimit());

        try {
            Wires.binaryWireForWrite(backing, -1L, 8L);
            fail("Expected IllegalArgumentException for negative position");
        } catch (IllegalArgumentException expected) {
            // expected
        }
        try {
            Wires.binaryWireForWrite(backing, 4L, -1L);
            fail("Expected IllegalArgumentException for negative length");
        } catch (IllegalArgumentException expected) {
            // expected
        }
        try {
            Wires.binaryWireForWrite(backing, Long.MAX_VALUE - 4L, 16L);
            fail("Expected ArithmeticException for overflowing position + length");
        } catch (ArithmeticException expected) {
            // expected
        }
    }

    @Test
    public void parseOneEmptyUsesOverflowFreeRangeCheckNearLongMax() throws Exception {
        expectException("Attempt to read method name/id");
        expectException("The previous message was");
        List<long[]> hexCalls = new ArrayList<>();
        Bytes<byte[]> recordingBytes = new VanillaBytes<byte[]>(BytesStore.wrap(new byte[64])) {
            @Override
            public String toHexString(long offset, long len) {
                hexCalls.add(new long[]{offset, len});
                return "";
            }
        };
        BinaryWire wire = new BinaryWire(recordingBytes);

        VanillaWireParser parser = new VanillaWireParser((name, in) -> {
        }, (id, in) -> {
        });
        Method m = VanillaWireParser.class.getDeclaredMethod("parseOneEmpty", WireIn.class, long.class);
        m.setAccessible(true);

        Field lastStartField = VanillaWireParser.class.getDeclaredField("lastStart");
        lastStartField.setAccessible(true);
        lastStartField.setLong(parser, Long.MAX_VALUE - 512L);
        // A previous message has a name. The initial sentinel is illegal in XML test reports.
        Field nameField = VanillaWireParser.class.getDeclaredField("lastEventName");
        nameField.setAccessible(true);
        StringBuilder name = (StringBuilder) nameField.get(parser);
        name.setLength(0);
        name.append("previous");

        m.invoke(parser, wire, Long.MAX_VALUE - 1L);
        assertEquals(2, hexCalls.size());
        assertEquals(Long.MAX_VALUE - 512L, hexCalls.get(1)[0]);
        assertEquals(511L, hexCalls.get(1)[1]);
    }
}
