/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class BinaryReadLengthRecursionTest extends WireTestCommon {

    @Test(timeout = 5000)
    public void readLengthHandlesManyTypePrefixesWithoutStackOverflow() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        int count = 20_000;
        for (int i = 0; i < count; i++) {
            bytes.writeUnsignedByte(BinaryWireCode.TYPE_PREFIX);
            bytes.writeUnsignedByte(1);
            bytes.writeUnsignedByte('A');
        }
        bytes.writeUnsignedByte(BinaryWireCode.NULL);
        BinaryWire wire = new BinaryWire(bytes);
        long len = ((BinaryWire.BinaryValueIn) wire.getValueIn()).readLength();
        assertEquals(1L, len);
    }
}
