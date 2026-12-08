/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.function.BiConsumer;
import java.util.function.LongUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NumericRangePolicyTest {

    static class Quantity extends SelfDescribingMarshallable {
        byte quantity = 23;
        int next = -1;
    }

    static class BoxedQuantity extends SelfDescribingMarshallable {
        Byte quantity = 23;
        int next = -1;
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"YAML_ONLY", "TEXT", "JSON_ONLY", "BINARY_LIGHT"})
    void dtoNarrowFieldFollowsRangePolicyAndPreservesFollowingField(WireType type) {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");

        Quantity ok = readDto(type, 100);
        assertEquals(100, ok.quantity);
        assertEquals(7, ok.next);

        if (strict) {
            assertThrows(IllegalStateException.class, () -> readDto(type, 300));
        } else {
            Quantity overflow = readDto(type, 300);
            assertEquals(23, overflow.quantity);
            assertEquals(7, overflow.next);
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"YAML_ONLY", "TEXT", "JSON_ONLY"})
    void dtoFlowFromStringFollowsRangePolicy(WireType type) {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");

        Quantity ok = type.fromString(Quantity.class, "{\"quantity\":100,\"next\":7}");
        assertEquals(100, ok.quantity);
        assertEquals(7, ok.next);

        if (strict) {
            assertThrows(IllegalStateException.class,
                    () -> type.fromString(Quantity.class, "{\"quantity\":300,\"next\":7}"));
        } else {
            Quantity overflow = type.fromString(Quantity.class, "{\"quantity\":300,\"next\":7}");
            assertEquals(23, overflow.quantity);
            assertEquals(7, overflow.next);
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"YAML_ONLY", "TEXT", "JSON_ONLY", "BINARY_LIGHT"})
    void boxedByteDtoFieldFollowsRangePolicy(WireType type) {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");

        BoxedQuantity ok = readBoxedDto(type, 100);
        assertEquals(Byte.valueOf((byte) 100), ok.quantity);
        assertEquals(7, ok.next);

        if (strict) {
            assertThrows(IllegalStateException.class, () -> readBoxedDto(type, 300));
        } else {
            BoxedQuantity overflow = readBoxedDto(type, 300);
            assertEquals(7, overflow.next);
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"YAML_ONLY", "TEXT", "JSON_ONLY", "BINARY_LIGHT"})
    void directCallbacksRespectRangePolicyAcrossWireTypes(WireType type) {
        checkCallback(type, Byte.MIN_VALUE, Byte.MAX_VALUE, v -> (byte) v, (in, r) -> in.int8(r, (a, v) -> a[0] = v));
        checkCallback(type, 0, 0xFF, v -> (short) v, (in, r) -> in.uint8(r, (a, v) -> a[0] = v));
        checkCallback(type, Short.MIN_VALUE, Short.MAX_VALUE, v -> (short) v, (in, r) -> in.int16(r, (a, v) -> a[0] = v));
        checkCallback(type, 0, 0xFFFF, v -> (int) v, (in, r) -> in.uint16(r, (a, v) -> a[0] = v));
        checkCallback(type, Integer.MIN_VALUE, Integer.MAX_VALUE, v -> (int) v, (in, r) -> in.int32(r, (a, v) -> a[0] = v));
        checkCallback(type, 0, 0xFFFFFFFFL, v -> v, (in, r) -> in.uint32(r, (a, v) -> a[0] = v));
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"YAML_ONLY", "TEXT", "JSON_ONLY", "BINARY_LIGHT"})
    void scalarUint16FollowsRangePolicyAcrossWireTypes(WireType type) {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        Bytes<?> validBytes = encodeFields(type, 65535);
        try {
            Wire wire = type.apply(validBytes);
            assertEquals(65535, wire.read("quantity").uint16());
            assertEquals(7, wire.read("next").int32());
        } finally {
            validBytes.releaseLast();
        }

        Bytes<?> overflowBytes = encodeFields(type, 65536);
        try {
            Wire wire = type.apply(overflowBytes);
            if (strict) {
                assertThrows(IllegalStateException.class, () -> wire.read("quantity").uint16());
            } else {
                assertEquals(65536, wire.read("quantity").uint16());
            }
            assertEquals(7, wire.read("next").int32());
        } finally {
            overflowBytes.releaseLast();
        }
    }

    @Test
    void directScalarInt8RejectsOverflowAndKeepsNextFieldAcrossFormats() {
        for (WireType type : new WireType[]{WireType.YAML_ONLY, WireType.TEXT, WireType.JSON_ONLY, WireType.BINARY_LIGHT}) {
            Bytes<?> bytes = encodeFields(type, 300);
            try {
                Wire wire = type.apply(bytes);
                assertThrows(IllegalStateException.class, () -> wire.read("quantity").int8());
                assertEquals(7, wire.read("next").int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    private static void checkCallback(WireType type, long min, long max, LongUnaryOperator narrow,
                                      BiConsumer<ValueIn, long[]> reader) {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        for (long value : new long[]{min, max, min - 1, max + 1}) {
            Bytes<?> bytes = encodeFields(type, value);
            try {
                Wire wire = type.apply(bytes);
                long[] delivered = {Long.MIN_VALUE};
                if (strict && (value < min || value > max)) {
                    assertThrows(IllegalStateException.class,
                            () -> reader.accept(wire.read("quantity"), delivered),
                            type + " value=" + value);
                    assertEquals(Long.MIN_VALUE, delivered[0]);
                } else {
                    reader.accept(wire.read("quantity"), delivered);
                    assertEquals(narrow.applyAsLong(value), delivered[0], type + " value=" + value);
                }
                assertEquals(7, wire.read("next").int32(), type + " next after value=" + value);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    private static Quantity readDto(WireType type, long quantity) {
        Bytes<?> bytes = encodeFields(type, quantity);
        try {
            Quantity dto = new Quantity();
            dto.readMarshallable(type.apply(bytes));
            return dto;
        } finally {
            bytes.releaseLast();
        }
    }

    private static BoxedQuantity readBoxedDto(WireType type, long quantity) {
        Bytes<?> bytes = encodeFields(type, quantity);
        try {
            BoxedQuantity dto = new BoxedQuantity();
            dto.readMarshallable(type.apply(bytes));
            return dto;
        } finally {
            bytes.releaseLast();
        }
    }

    private static Bytes<?> encodeFields(WireType type, long quantity) {
        if (type == WireType.BINARY_LIGHT) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            Wire wire = type.apply(bytes);
            wire.write("quantity").int64(quantity);
            wire.write("next").int32(7);
            return bytes;
        }
        if (type == WireType.JSON_ONLY)
            return Bytes.from("{\"quantity\":" + quantity + ",\"next\":7}");
        return Bytes.from("quantity: " + quantity + "\nnext: 7\n");
    }
}
