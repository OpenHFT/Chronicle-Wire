/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A double read as an int, short or byte from a binary wire, as it can be read as a long.
 */
class BinaryFloatAsIntTest extends WireTestCommon {

    private static Wire wireWith(WireType wireType, double value) {
        Wire wire = wireType.apply(Bytes.allocateElasticOnHeap());
        wire.write("value").float64(value);
        wire.write("next").int32(7);
        return wire;
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "BINARY_LIGHT"})
    void doubleFieldReadIntoNarrowerFields(WireType wireType) {
        Source source = new Source();
        source.asInt = 65536;
        source.asInteger = 1e6;
        source.asShort = 1234.5678;
        source.asByte = -100.5;
        source.next = 7;
        Wire wire = wireType.apply(Bytes.allocateElasticOnHeap());
        wire.write("dto").marshallable(source);

        Target target = new Target();
        wire.read("dto").marshallable(target);

        assertEquals(65536, target.asInt);
        assertEquals(1000000, target.asInteger);
        assertEquals(1234, target.asShort);
        assertEquals(-100, target.asByte);
        assertEquals(7, target.next);
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "BINARY_LIGHT", "TEXT"})
    void fractionIsDropped(WireType wireType) {
        for (double value : new double[]{0.01, 5.25, 100.5, 127.9}) {
            int expected = (int) value;
            assertEquals(expected, wireWith(wireType, value).read("value").int8());
            assertEquals(expected, wireWith(wireType, value).read("value").int16());
            assertEquals(expected, wireWith(wireType, value).read("value").uint16());
            assertEquals(expected, wireWith(wireType, value).read("value").int32());
            assertEquals(expected, wireWith(wireType, value).read("value").int64());
        }
        assertEquals(-2, wireWith(wireType, -2.75).read("value").int32());

        Wire wire = wireWith(wireType, 100.5);
        assertEquals(100, wire.read("value").int32());
        assertEquals(7, wire.read("next").int32());
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "BINARY_LIGHT"})
    void wholeIntRange(WireType wireType) {
        for (double value : new double[]{65535, 65536, 16777217, Integer.MAX_VALUE, Integer.MIN_VALUE})
            assertEquals((int) value, wireWith(wireType, value).read("value").int32());
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "BINARY_LIGHT"})
    void valueOutOfRangeIsRefused(WireType wireType) {
        assertThrows(IllegalStateException.class, () -> wireWith(wireType, 200.5).read("value").int8());
        assertThrows(IllegalStateException.class, () -> wireWith(wireType, 65536).read("value").int16());
        assertThrows(IllegalStateException.class, () -> wireWith(wireType, -2.75).read("value").uint16());
        for (double value : new double[]{3e9, -3e9, 1e300, Double.NaN, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalStateException.class, () -> wireWith(wireType, value).read("value").int32());
            assertThrows(IllegalStateException.class, () -> wireWith(wireType, value).read("value").uint16());
        }
    }

    static class Source extends SelfDescribingMarshallable {
        double asInt;
        double asInteger;
        double asShort;
        double asByte;
        int next;
    }

    static class Target extends SelfDescribingMarshallable {
        int asInt;
        Integer asInteger;
        short asShort;
        byte asByte;
        int next;
    }
}
