/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.ObjectInput;
import static org.junit.jupiter.api.Assertions.*;

class ObjectInputDocumentTest {
    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"RAW", "BINARY", "FIELDLESS_BINARY", "TEXT", "YAML_ONLY"})
    void nextDocumentReadsItsOwnArray(WireType type) throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            try (DocumentContext first = wire.writingDocument()) {
                first.wire().objectOutput().write(new byte[]{11, 22, 33, 44});
            }
            try (DocumentContext second = wire.writingDocument()) {
                second.wire().objectOutput().write(new byte[]{55, 66});
            }
            ObjectInput input = wire.objectInput();
            byte[] pair = new byte[2];
            try (DocumentContext first = wire.readingDocument()) {
                assertTrue(first.isPresent());
                input.readFully(pair);
                assertArrayEquals(new byte[]{11, 22}, pair);
            }
            try (DocumentContext second = wire.readingDocument()) {
                assertTrue(second.isPresent());
                input.readFully(pair);
                assertArrayEquals(new byte[]{55, 66}, pair);
            }
        } finally {
            bytes.releaseLast();
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"RAW", "BINARY", "FIELDLESS_BINARY", "TEXT", "YAML_ONLY"})
    void reopeningADocumentStartsANewArrayRead(WireType type) throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        Bytes<?> firstArray = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            try (DocumentContext write = wire.writingDocument()) {
                write.wire().objectOutput().write(new byte[]{11, 22, 33, 44});
                write.wire().objectOutput().write(new byte[]{55, 66});
            }
            ObjectInput input = wire.objectInput();
            byte[] pair = new byte[2];
            try (DocumentContext first = wire.readingDocument(0)) {
                assertTrue(first.isPresent());
                input.readFully(pair);
                assertArrayEquals(new byte[]{11, 22}, pair);
            }
            try (DocumentContext reopened = wire.readingDocument(0)) {
                assertTrue(reopened.isPresent());
                reopened.wire().getValueIn().bytes(firstArray);
                assertArrayEquals(new byte[]{11, 22, 33, 44}, firstArray.toByteArray());
                input.readFully(pair);
                assertArrayEquals(new byte[]{55, 66}, pair);
            }
        } finally {
            firstArray.releaseLast();
            bytes.releaseLast();
        }
    }
}
