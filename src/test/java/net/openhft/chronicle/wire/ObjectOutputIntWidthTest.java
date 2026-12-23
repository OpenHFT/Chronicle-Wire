/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.io.ObjectInput;
import java.io.ObjectOutput;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ObjectOutputIntWidthTest {
    @Test
    void rawIntLeavesTheFollowingFieldAtItsRecordedOffset() throws Exception {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.RAW.apply(bytes);
            ObjectOutput output = wire.objectOutput();
            output.writeInt(19001);
            output.writeLong(0x1122334455667788L);
            assertEquals(12, bytes.writePosition());
            ObjectInput input = wire.objectInput();
            assertEquals(19001, input.readInt());
            assertEquals(0x1122334455667788L, input.readLong());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void signedIntRangeRoundTripsAcrossWireTypes() throws Exception {
        int[] values = {Integer.MIN_VALUE, -1, 0, 65535, 65536, Integer.MAX_VALUE};
        for (WireType type : new WireType[]{WireType.RAW, WireType.BINARY, WireType.TEXT}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = type.apply(bytes);
                ObjectOutput output = wire.objectOutput();
                for (int value : values)
                    output.writeInt(value);
                ObjectInput input = wire.objectInput();
                for (int value : values)
                    assertEquals(value, input.readInt(), type::name);
            } finally {
                bytes.releaseLast();
            }
        }
    }
}
