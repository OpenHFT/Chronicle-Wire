/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class JsonTaggedWriterTest extends WireTestCommon {
    @Test
    void taggedWriterPreservesBinaryAndLiteralFields() {
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        Bytes<?> data = Bytes.wrapForRead(new byte[]{9, 1, 2, 3, -1});
        Bytes<?> asciiStore = Bytes.from("AB");
        try {
            data.readPosition(1);
            JSONWire writer = new JSONWire(out).tagBinary(true);
            writer.getValueOut().marshallable(w -> {
                w.write("literal").text("AQID/w==");
                w.write("data").bytes(data);
                w.write("asciiStore").bytes(asciiStore);
                w.write("asciiBytes").bytes(new byte[]{65, 66});
                w.write("empty").bytes(new byte[0]);
                w.write("sequence").int32(17);
            });
            assertEquals(1, data.readPosition());
            assertEquals(0, asciiStore.readPosition());
            assertTrue(out.toString().contains("\"@!binary\""), out::toString);
            new JSONWire(out).getValueIn().marshallable(w -> {
                assertEquals("AQID/w==", w.read("literal").text());
                assertArrayEquals(new byte[]{1, 2, 3, -1}, w.read("data").bytes());
                assertArrayEquals("AB".getBytes(StandardCharsets.US_ASCII), w.read("asciiStore").bytes());
                assertArrayEquals("AB".getBytes(StandardCharsets.US_ASCII), w.read("asciiBytes").bytes());
                assertArrayEquals(new byte[0], w.read("empty").bytes());
                assertEquals(17, w.read("sequence").int32());
            });
        } finally {
            asciiStore.releaseLast();
            data.releaseLast();
            out.releaseLast();
        }
    }

    @Test
    void taggedWriterWithUseTypesWrapsAsciiBytesStoreWhileTextStaysPlain() {
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        Bytes<?> asciiStore = Bytes.from("AB");
        try {
            JSONWire writer = new JSONWire(out).useTypes(true).tagBinary(true);
            writer.getValueOut().marshallable(w -> {
                w.write("plainText").text("AB");
                w.write("asciiStore").bytes(asciiStore);
                w.write("sequence").int32(19);
            });
            String json = out.toString();
            assertTrue(json.contains("\"plainText\":\"AB\""), json);
            assertTrue(json.contains("\"asciiStore\":{\"@!binary\":\"QUI=\"}"), json);
            new JSONWire(out).useTypes(true).getValueIn().marshallable(w -> {
                assertEquals("AB", w.read("plainText").text());
                assertArrayEquals("AB".getBytes(StandardCharsets.US_ASCII), w.read("asciiStore").bytes());
                assertEquals(19, w.read("sequence").int32());
            });
        } finally {
            asciiStore.releaseLast();
            out.releaseLast();
        }
    }

    @Test
    void disabledWriterKeepsTheReleasedStringRepresentation() {
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        try {
            JSONWire writer = new JSONWire(out).tagBinary(false);
            writer.getValueOut().bytes(new byte[]{1, 2, 3, -1});
            assertEquals("\"AQID/w==\"", out.toString());
        } finally {
            out.releaseLast();
        }
    }
}
