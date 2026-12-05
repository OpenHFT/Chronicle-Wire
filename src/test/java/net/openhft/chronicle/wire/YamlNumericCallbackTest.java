/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.*;

class YamlNumericCallbackTest extends WireTestCommon {
    private static final List<BiConsumer<ValueIn, double[]>> READERS = Arrays.asList(
            (in, out) -> in.int8(out, (a, v) -> a[0] = v),
            (in, out) -> in.uint8(out, (a, v) -> a[0] = v),
            (in, out) -> in.int16(out, (a, v) -> a[0] = v),
            (in, out) -> in.uint16(out, (a, v) -> a[0] = v),
            (in, out) -> in.int32(out, (a, v) -> a[0] = v),
            (in, out) -> in.uint32(out, (a, v) -> a[0] = v),
            (in, out) -> in.int64(out, (a, v) -> a[0] = v),
            (in, out) -> in.float32(out, (a, v) -> a[0] = v),
            (in, out) -> in.float64(out, (a, v) -> a[0] = v));

    @Test
    void taggedAnchoredAndAliasedNumbersReachAllCallbacks() {
        for (BiConsumer<ValueIn, double[]> read : READERS) {
            Bytes<?> bytes = Bytes.from("a: &x 7\nb: *x\nc: !int 9\nqty: 17\n");
            try {
                Wire wire = WireType.YAML_ONLY.apply(bytes);
                double[] result = {-1};
                read.accept(wire.read("a"), result);
                assertEquals(7, result[0]);
                result[0] = -2;
                read.accept(wire.read("b"), result);
                assertEquals(7, result[0]);
                read.accept(wire.read("c"), result);
                assertEquals(9, result[0]);
                assertEquals(17, wire.read("qty").int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void collectionsNeverInvokeNumericCallbacks() {
        for (BiConsumer<ValueIn, double[]> read : READERS) {
            for (String text : new String[]{
                    "[ 1, 2 ]",
                    "{ v: 7 }",
                    "\n  - 1\n  - 2",
                    "\n  v: 7"
            }) {
                Bytes<?> bytes = Bytes.from("n: " + text + "\nqty: 17\n");
                try {
                    Wire wire = WireType.YAML_ONLY.apply(bytes);
                    double[] result = {-1};
                    assertThrows(UnsupportedOperationException.class, () -> read.accept(wire.read("n"), result));
                    assertEquals(-1, result[0]);
                } finally {
                    bytes.releaseLast();
                }
            }
        }
    }

    @Test
    void aliasedCollectionsNeverInvokeNumericCallbacks() {
        for (BiConsumer<ValueIn, double[]> read : READERS) {
            for (boolean isMap : new boolean[]{false, true}) {
                String yaml = isMap
                        ? "src: &c { v: 7 }\nn: *c\nqty: 17\n"
                        : "src: &c [ 1, 2 ]\nn: *c\nqty: 17\n";
                Bytes<?> bytes = Bytes.from(yaml);
                try {
                    Wire wire = WireType.YAML_ONLY.apply(bytes);
                    Object anchored = wire.read("src").object();
                    if (isMap)
                        assertTrue(anchored instanceof Map);
                    else
                        assertTrue(anchored instanceof List);
                    double[] result = {-1};
                    assertThrows(UnsupportedOperationException.class, () -> read.accept(wire.read("n"), result));
                    assertEquals(-1, result[0]);
                } finally {
                    bytes.releaseLast();
                }
            }
        }
    }

    @Test
    void integralAndFractionalNumbersKeepTheirCallbackSpelling() {
        Bytes<?> bytes = Bytes.from("i: -7\nf: &x 1.25\ng: *x\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(bytes);
            double[] result = {0};
            wire.read("i").int16(result, (a, v) -> a[0] = v);
            assertEquals(-7, result[0]);
            wire.read("f").float32(result, (a, v) -> a[0] = v);
            assertEquals(1.25, result[0]);
            result[0] = 0;
            wire.read("g").float64(result, (a, v) -> a[0] = v);
            assertEquals(1.25, result[0]);
        } finally {
            bytes.releaseLast();
        }
    }
}
