/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.util.BitSet;

import static org.junit.Assume.assumeFalse;

public class BitSetTest extends WireTestCommon {

    @Before
    public void hasDirect() {
        assumeFalse(Jvm.maxDirectMemory() == 0);
    }

    // Test the equality of a BitSet after being written and read from a wire
    @Test
    public void testBitSetEquals() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.TEXT.apply(b);

            BitSet original = new BitSet(64);
            original.set(10);
            wire.getValueOut().object(original);

            BitSet read = wire.getValueIn().object(BitSet.class);
            Assert.assertEquals(original, read);
        } finally {
            b.releaseLast();
        }
    }

    // Test the equality of a BitSet with multiple bits set after being written and read from a wire
    @Test
    public void testBitSetEquals2() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.TEXT.apply(b);

            BitSet original = new BitSet(64);
            original.set(10);
            original.set(89);
            wire.getValueOut().object(original);

            BitSet read = wire.getValueIn().object(BitSet.class);
            Assert.assertEquals(original, read);
        } finally {
            b.releaseLast();
        }
    }

    // Test the conversion of a BitSet to text format after being written to a wire
    @Test
    public void testBitSetToText() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.TEXT.apply(b);

            BitSet bs = new BitSet(64);
            bs.set(10);

            wire.getValueOut().object(bs);
            Assert.assertEquals("!!bitset [\n" +
                    "  1024,\n" +
                    "  # 0000000000000000000000000000000000000000000000000000010000000000\n" +
                    "]\n", wire.toString());
        } finally {
            b.releaseLast();
        }
    }

    // Test the conversion of a BitSet with multiple bits set to text format after being written to a wire
    @Test
    public void testBitSet2ToText() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.TEXT.apply(b);

            BitSet bs = new BitSet(64);
            bs.set(10);
            bs.set(89);
            wire.getValueOut().object(bs);
            Assert.assertEquals("!!bitset [\n" +
                    "  1024,\n" +
                    "  # 0000000000000000000000000000000000000000000000000000010000000000\n" +
                    "  33554432,\n" +
                    "  # 0000000000000000000000000000000000000010000000000000000000000000\n" +
                    "]\n", wire.toString());
        } finally {
            b.releaseLast();
        }
    }

    @Test
    public void reusedBinaryBitSetMatchesFreshRead() {
        assertReusedBitSet(WireType.BINARY);
    }

    @Test
    public void reusedTextBitSetMatchesFreshRead() {
        assertReusedBitSet(WireType.TEXT);
    }

    private void assertReusedBitSet(WireType type) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            BitSet growing = new BitSet(256);
            BitSet empty = new BitSet(256);
            growing.set(130);
            growing.clear(130);
            growing.set(3);
            BitSet high = new BitSet();
            high.set(192);
            BitSet using = new BitSet();
            using.set(511);
            for (BitSet expected : new BitSet[]{high, empty, growing, empty}) {
                wire.write("set").object(expected);
                wire.write("next").int32(37);
                long start = bytes.readPosition();
                BitSet fresh = wire.read("set").object(BitSet.class);
                long end = bytes.readPosition();
                bytes.readPosition(start);
                Assert.assertSame(using, wire.read("set").object(using, BitSet.class));
                Assert.assertEquals(end, bytes.readPosition());
                Assert.assertEquals(37, wire.read("next").int32());
                Assert.assertEquals(expected, fresh);
                Assert.assertEquals(fresh.isEmpty(), using.isEmpty());
                Assert.assertEquals(fresh.length(), using.length());
                Assert.assertEquals(fresh, using);
                Assert.assertEquals(fresh.nextSetBit(0), using.nextSetBit(0));
            }
        } finally {
            bytes.releaseLast();
        }
    }

    // Test reading a BitSet into an existing BitSet instance using 'using' from a wire
    @Test
    public void testBitSetUsing() {

        BitSet using = new BitSet(4);
        using.set(1);

        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.TEXT.apply(b);

            BitSet original = new BitSet(64);
            original.set(10);
            original.set(89);
            wire.getValueOut().object(original);

            BitSet read = wire.getValueIn().object(using, BitSet.class);
            Assert.assertEquals(original, read);
        } finally {
            b.releaseLast();
        }
    }
}
