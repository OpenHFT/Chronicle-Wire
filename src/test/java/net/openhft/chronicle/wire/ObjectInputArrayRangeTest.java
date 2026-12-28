/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInput;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class ObjectInputArrayRangeTest {
    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"RAW", "BINARY", "FIELDLESS_BINARY", "TEXT", "YAML_ONLY"})
    void partialReadKeepsTheDestinationWindowAndFollowingValue(WireType type) throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            wire.objectOutput().write(new byte[]{11, 22, 33, 44});
            wire.objectOutput().write(new byte[]{55, 66});
            ObjectInput input = wire.objectInput();
            byte[] window = {-1, -1, -1, -1, -1};
            assertEquals(0, input.read(window, window.length, 0));
            assertEquals(2, input.read(window, 1, 2));
            assertArrayEquals(new byte[]{-1, 11, 22, -1, -1}, window);
            assertEquals(33, input.read());
            Arrays.fill(window, (byte) -1);
            input.readFully(window, 1, 3);
            assertArrayEquals(new byte[]{-1, 44, 55, 66, -1}, window);
            assertEquals(-1, input.read(window));
            assertThrows(EOFException.class, () -> input.readFully(window, 1, 1));
            assertEquals(0, input.read(window, 3, 0));
        } finally {
            bytes.releaseLast();
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"RAW", "BINARY", "FIELDLESS_BINARY", "TEXT", "YAML_ONLY"})
    void positiveSkipConsumesTheBufferedSuffixBeforeTheNextField(WireType type) throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            wire.objectOutput().write(new byte[]{11, 22, 33, 44});
            wire.objectOutput().write(new byte[]{55, 66});
            ObjectInput input = wire.objectInput();
            byte[] pair = new byte[2];
            input.readFully(pair);
            assertArrayEquals(new byte[]{11, 22}, pair);
            assertEquals(1, input.skip(1));
            assertEquals(44, input.read());
            input.readFully(pair);
            assertArrayEquals(new byte[]{55, 66}, pair);
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void readsPastAnEmptyBinaryValueWithoutChangingItsEncoding() throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.objectOutput().write(new byte[0]);
            wire.objectOutput().write(new byte[]{42});
            byte[] next = new byte[1];
            assertEquals(1, wire.objectInput().read(next));
            assertEquals(42, next[0]);
            assertEquals(-1, wire.objectInput().read(next));
        } finally {
            bytes.releaseLast();
        }
    }
}
