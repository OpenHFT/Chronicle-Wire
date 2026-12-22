/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

public class DoubleArrayDeltaTest {
    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "TEXT", "YAML"})
    void readsExistingNanAnchorRepresentation(WireType type) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            wire.write("v").array(new double[]{Double.NaN, -2.5}, 2);
            double[] result = new double[2];
            assertEquals(2, wire.read("v").arrayDelta(result));
            assertArrayEquals(new double[]{Double.NaN, -2.5}, result, 0.0);
        } finally {
            bytes.releaseLast();
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "TEXT", "YAML"})
    void nanAnchorAndFiniteDeltas(WireType type) {
        checkDelta(type, new double[]{Double.NaN, 1.25, -2.5, Double.NaN}, new double[]{Double.NaN, 1.25, -2.5, Double.NaN});
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "TEXT", "YAML"})
    void singleNanAnchor(WireType type) {
        checkDelta(type, new double[]{Double.NaN}, new double[]{Double.NaN});
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "YAML"})
    void shortDestination(WireType type) {
        checkDelta(type, new double[]{Double.NaN, -2.5, 3.0}, new double[]{Double.NaN, -2.5});
    }

    @Test
    void textRequiresEnoughSpaceToFinishTheSequence() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.TEXT.apply(bytes);
            wire.write("v").arrayDelta(new double[]{Double.NaN, -2.5, 3.0}, 3);
            double[] result = new double[2];
            assertThrows(IORuntimeException.class, () -> wire.read("v").arrayDelta(result));
            assertArrayEquals(new double[]{Double.NaN, -2.5}, result, 0.0);
        } finally {
            bytes.releaseLast();
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "TEXT", "YAML"})
    void finiteAnchor(WireType type) {
        checkDelta(type, new double[]{1.0, 1.25}, new double[]{1.0, 1.25});
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"BINARY", "TEXT", "YAML"})
    void infiniteAnchor(WireType type) {
        checkDelta(type, new double[]{Double.POSITIVE_INFINITY, 1.0}, new double[]{Double.POSITIVE_INFINITY, Double.NaN});
    }

    private static void checkDelta(WireType type, double[] input, double[] expected) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            wire.write("v").arrayDelta(input, input.length);
            double[] result = new double[expected.length];
            assertEquals(expected.length, wire.read("v").arrayDelta(result));
            assertArrayEquals(expected, result, 0.0);
        } finally {
            bytes.releaseLast();
        }
    }
}
