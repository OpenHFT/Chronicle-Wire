/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class BinaryNumericReadTest {
    private final Bytes<?> bytes = Bytes.allocateElasticOnHeap();
    private final Wire wire = WireType.BINARY_LIGHT.apply(bytes);

    @AfterEach
    void releaseBytes() {
        bytes.releaseLast();
    }

    private ValueIn field(Consumer<ValueOut> write) {
        bytes.clear();
        write.accept(wire.write("a"));
        wire.write("next").int64(99);
        return wire.read("a");
    }

    private void nextField() {
        assertEquals(99, wire.read("next").int64());
    }

    @Test
    void signedAndUnsignedCallbacksRespectRangePolicy() {
        boundaries(Byte.MIN_VALUE, Byte.MAX_VALUE, v -> (byte) v, (in, result) -> in.int8(result, (r, v) -> r[0] = v));
        boundaries(0, 255, v -> (short) v, (in, result) -> in.uint8(result, (r, v) -> r[0] = v));
        boundaries(Short.MIN_VALUE, Short.MAX_VALUE, v -> (short) v, (in, result) -> in.int16(result, (r, v) -> r[0] = v));
        boundaries(0, 65535, v -> (int) v, (in, result) -> in.uint16(result, (r, v) -> r[0] = v));
        boundaries(Integer.MIN_VALUE, Integer.MAX_VALUE, v -> (int) v, (in, result) -> in.int32(result, (r, v) -> r[0] = v));
        boundaries(0, 0xffffffffL, v -> v, (in, result) -> in.uint32(result, (r, v) -> r[0] = v));
    }

    private void boundaries(long min, long max, LongUnaryOperator narrow, BiConsumer<ValueIn, long[]> read) {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        for (boolean text : new boolean[]{false, true}) {
            for (long value : new long[]{min, max, min - 1, max + 1}) {
                ValueIn in = field(out -> {
                    if (text)
                        out.text(Long.toString(value));
                    else
                        out.int64(value);
                });
                long[] delivered = {Long.MIN_VALUE};
                if (strict && (value < min || value > max)) {
                    assertThrows(IllegalStateException.class, () -> read.accept(in, delivered));
                    assertEquals(Long.MIN_VALUE, delivered[0]);
                } else {
                    read.accept(in, delivered);
                    assertEquals(narrow.applyAsLong(value), delivered[0]);
                }
                nextField();
            }
        }
    }

    @Test
    void scalarUint16RespectsRangePolicy() {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        assertEquals(65535, field(out -> out.int64(65535)).uint16());
        nextField();
        if (strict) {
            assertThrows(IllegalStateException.class, () -> field(out -> out.int64(65536)).uint16());
        } else {
            assertEquals(65536, field(out -> out.int64(65536)).uint16());
        }
        nextField();
        assertThrows(IllegalStateException.class, () -> field(out -> out.int64(-1)).uint16());
        nextField();
    }

    @Test
    void textNumericCallbacksConsumeExactlyOneValue() {
        long[] integer = {0};
        field(out -> out.text("2.5")).int64(integer, (r, v) -> r[0] = v);
        assertEquals(3, integer[0]);
        nextField();
        double[] floating = {0};
        field(out -> out.text("1.5")).float64(floating, (r, v) -> r[0] = v);
        assertEquals(1.5, floating[0]);
        nextField();
        // Above the halfway point for float, but rounds to that halfway point as double.
        String close = "1.000000059604644775390625000001";
        field(out -> out.text(close)).float32(floating, (r, v) -> r[0] = v);
        assertEquals(Math.nextUp(1.0f), (float) floating[0]);
        nextField();
    }

    @Test
    void unreadableTextAndExplicitNullKeepTheirCallbackContracts() {
        long[] delivered = {21};
        for (String value : new String[]{"", "abc"}) {
            assertThrows(NumberFormatException.class, () -> field(out -> out.text(value)).int64(delivered, (r, v) -> r[0] = v));
            assertEquals(21, delivered[0]);
            nextField();
            ValueIn scalar = field(out -> out.text(value));
            if (value.isEmpty())
                assertEquals(Long.MIN_VALUE, scalar.int64());
            else
                assertThrows(NumberFormatException.class, scalar::int64);
            nextField();
        }
        assertThrows(UnsupportedOperationException.class, () -> field(out -> out.text((String) null)).int64(delivered, (r, v) -> r[0] = v));
        assertEquals(21, delivered[0]);
        nextField();
    }

    @Test
    void skipPaddingBeforeTextNullAndDoubleValues() {
        wire.addPadding(2);
        wire.getValueOut().text((String) null);
        wire.addPadding(8);
        wire.getValueOut().float64(7.25);
        wire.getValueOut().int64(99);
        assertNull(wire.getValueIn().text());
        assertEquals(7.25, wire.getValueIn().float64());
        assertEquals(99, wire.getValueIn().int64());
    }

    @Test
    void callbacksReadPastLeadingComments() {
        for (boolean wide : new boolean[]{true, false}) {
            bytes.clear();
            wire.write("a");
            wire.writeComment("unit");
            wire.getValueOut().int64(5);
            wire.write("next").int64(99);
            long[] result = {0};
            if (wide)
                wire.read("a").int64(result, (r, v) -> r[0] = v);
            else
                wire.read("a").int16(result, (r, v) -> r[0] = v);
            assertEquals(5, result[0]);
            nextField();
        }
    }
}
