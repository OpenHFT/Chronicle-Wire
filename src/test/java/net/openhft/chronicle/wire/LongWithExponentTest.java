/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A double such as 25000.0 is written as 25E3, which has to be readable as a whole number.
 */
class LongWithExponentTest extends WireTestCommon {

    static class Doubles extends SelfDescribingMarshallable {
        double size;
        double lots;
        double price;
    }

    static class Whole extends SelfDescribingMarshallable {
        long size;
        int lots;
        double price;
    }

    private static Wire wire(WireType wireType, String number) {
        return wireType.apply(Bytes.from(wireType == WireType.JSON
                ? "{\"a\":" + number + ",\"b\":7}"
                : "a: " + number + "\nb: 7\n"));
    }

    private static void assertLong(long expected, String number, WireType wireType) {
        Wire wire = wire(wireType, number);
        assertEquals(expected, wire.read("a").int64(), number);
        assertEquals(7, wire.read("b").int64(), "after " + number);
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY", "JSON"})
    void doubleFieldsAreReadAsWholeNumbers(WireType wireType) {
        for (double d : new double[]{1500, 25000, 1000000, -25000, 12345678}) {
            Doubles doubles = new Doubles();
            doubles.size = d;
            doubles.lots = d;
            doubles.price = 9.5;
            Wire wire = wireType.apply(Bytes.allocateElasticOnHeap());
            wire.write("o").marshallable(doubles);

            Whole whole = new Whole();
            wire.read("o").marshallable(whole);

            assertEquals((long) d, whole.size);
            assertEquals((int) d, whole.lots);
            assertEquals(9.5, whole.price);
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY", "JSON"})
    void numbersWithAnExponent(WireType wireType) {
        assertLong(100_000, "1e5", wireType);
        assertLong(100_000, "1E+5", wireType);
        assertLong(-2_500_000, "-2.5e6", wireType);
        assertLong(12, "1.25E1", wireType);
        assertLong(0, "5E-3", wireType);
        assertLong(0, "0E999999999", wireType);
        assertLong(Long.MAX_VALUE, "9.223372036854775807E18", wireType);
        assertLong(Long.MIN_VALUE, "-9.223372036854775808E18", wireType);
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY", "JSON"})
    void quotedNumberAndSequence(WireType wireType) {
        assertLong(25_000, "\"25E3\"", wireType);
        Wire wire = wire(wireType, "[1E3, 2E3]");
        assertEquals("[1000, 2000]", wire.read("a").list(Long.class).toString());
        assertEquals(7, wire.read("b").int64());
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY", "JSON"})
    void numbersWithoutAnExponentAreUnchanged(WireType wireType) {
        assertLong(12345, "12345", wireType);
        assertLong(-7, "-7", wireType);
        assertLong(100, "100.5", wireType);
        assertLong(0x1E, "0x1E", wireType);
        assertLong(1_000, "1_000", wireType);
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY", "JSON"})
    void outOfRange(WireType wireType) {
        assertThrows(IORuntimeException.class, () -> wire(wireType, "9.3E18").read("a").int64());
        assertThrows(IORuntimeException.class, () -> wire(wireType, "1E999999999").read("a").int64());
    }
}
