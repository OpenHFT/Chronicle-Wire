/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.MethodId;
import net.openhft.chronicle.bytes.MethodReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class GeneratedMethodReaderMethodIdRangeTest {
    public interface Data {
        @MethodId(5) void transfer(long value);
    }

    public interface Edges {
        @MethodId(Integer.MIN_VALUE) void first(long value);
        @MethodId(Integer.MAX_VALUE) void last(long value);
    }

    public interface Meta {
        @MethodId(7) void mark(long value);
    }

    private static void write(Wire wire, long id, boolean metadata, long value) {
        try (DocumentContext dc = wire.writingDocument(metadata)) {
            dc.wire().bytes().writeUnsignedByte(BinaryWireCode.FIELD_NUMBER);
            dc.wire().bytes().writeStopBit(id);
            dc.wire().getValueOut().int64(value);
        }
    }

    @Test
    void outOfRangeDataIdSkipsItsValueAndPreservesTheNextCall() {
        for (long id : new long[]{0x1_0000_0005L, -0xffff_fffbL, 0x8000_0005L,
                (long) Integer.MAX_VALUE + 1, (long) Integer.MIN_VALUE - 1, Long.MIN_VALUE, Long.MAX_VALUE}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = WireType.BINARY.apply(bytes);
                write(wire, id, false, 17);
                write(wire, 5, false, 42);
                List<String> unknown = new ArrayList<>();
                List<Long> calls = new ArrayList<>();
                MethodReader reader = wire.methodReaderBuilder().defaultParselet((name, in) -> {
                    unknown.add(name.toString());
                    in.skipValue();
                }).build((Data) calls::add);
                assertFalse(reader instanceof VanillaMethodReader);
                assertTrue(reader.readOne());
                assertTrue(calls.isEmpty(), Long.toString(id));
                assertTrue(reader.readOne());
                assertEquals(Collections.singletonList(Long.toString(id)), unknown);
                assertEquals(Collections.singletonList(42L), calls);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void outOfRangeMetadataIdPreservesTheFollowingMetadataDocument() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            write(wire, 0x1_0000_0007L, true, 11);
            write(wire, 7, true, 42);
            List<Long> metadata = new ArrayList<>();
            MethodReader reader = wire.methodReaderBuilder().metaDataHandler((Meta) metadata::add)
                    .build((Data) value -> fail("Unexpected data call"));
            assertFalse(reader instanceof VanillaMethodReader);
            assertTrue(reader.readOne());
            assertTrue(metadata.isEmpty());
            assertTrue(reader.readOne());
            assertEquals(Collections.singletonList(42L), metadata);
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void bothSignedIntEndpointsDispatch() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            write(wire, Integer.MIN_VALUE, false, 11);
            write(wire, Integer.MAX_VALUE, false, 42);
            List<String> calls = new ArrayList<>();
            MethodReader reader = wire.methodReader(new Edges() {
                public void first(long value) { calls.add("first " + value); }
                public void last(long value) { calls.add("last " + value); }
            });
            assertFalse(reader instanceof VanillaMethodReader);
            assertTrue(reader.readOne());
            assertTrue(reader.readOne());
            assertEquals(Arrays.asList("first 11", "last 42"), calls);
        } finally {
            bytes.releaseLast();
        }
    }
}
