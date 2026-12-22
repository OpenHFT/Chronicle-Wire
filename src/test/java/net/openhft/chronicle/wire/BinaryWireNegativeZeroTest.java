/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BinaryWireNegativeZeroTest {
    private final Bytes<?> bytes = Bytes.allocateElasticOnHeap();

    @AfterEach
    void releaseBytes() {
        bytes.releaseLast();
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "BINARY_LIGHT", "FIELDLESS_BINARY", "TEXT"})
    void scalarZeroesKeepTheirSign(WireType type) {
        Wire wire = type.apply(bytes);
        wire.write("x").float64(-0.0d);
        wire.write("y").float32(-0.0f);
        wire.write("p").float64(0.0d);
        wire.write("q").float32(0.0f);
        assertEquals(Long.MIN_VALUE, Double.doubleToRawLongBits(wire.read("x").float64()));
        assertEquals(Integer.MIN_VALUE, Float.floatToRawIntBits(wire.read("y").float32()));
        assertEquals(0L, Double.doubleToRawLongBits(wire.read("p").float64()));
        assertEquals(0, Float.floatToRawIntBits(wire.read("q").float32()));
    }

    static class Values extends SelfDescribingMarshallable {
        double d;
        float f;
        List<Double> samples;
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "BINARY_LIGHT", "FIELDLESS_BINARY", "TEXT"})
    void dtoAndListKeepNegativeZero(WireType type) {
        Wire wire = type.apply(bytes);
        Values sent = new Values();
        sent.d = -0.0;
        sent.f = -0.0f;
        sent.samples = Arrays.asList(3.0, -0.0);
        wire.getValueOut().object(sent);
        Values read = wire.getValueIn().object(Values.class);
        assertEquals(Long.MIN_VALUE, Double.doubleToRawLongBits(read.d));
        assertEquals(Integer.MIN_VALUE, Float.floatToRawIntBits(read.f));
        assertEquals(Arrays.asList(3.0, -0.0), read.samples);
    }
}
