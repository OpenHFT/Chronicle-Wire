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

    static class NullableBytesDto extends SelfDescribingMarshallable {
        Bytes<?> nullField;
        Bytes<?> literalNullField;
        Bytes<?> binaryField;
        int after;
    }

    @Test
    void taggedWriterEmitsJsonNullForNullByteArrayAndBytesStore() {
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        Bytes<?> targetOut = Bytes.from("stale");
        Bytes<?> targetBytes = Bytes.from("stale-text");
        try {
            JSONWire writer = new JSONWire(out).tagBinary(true);
            writer.getValueOut().marshallable(w -> {
                w.write("nullTypedBytes").bytes("!binary", (byte[]) null);
                w.write("nullPlainBytes").bytes((byte[]) null);
                w.write("nullStore").bytes("!binary", (net.openhft.chronicle.bytes.BytesStore<?, ?>) null);
                w.write("nullBytesOut").bytes((byte[]) null);
                w.write("nullTextTo").bytes((byte[]) null);
                w.write("literalNullText").text("null");
                w.write("after").int32(42);
            });
            assertEquals("{\"nullTypedBytes\":null,\"nullPlainBytes\":null,\"nullStore\":null,"
                    + "\"nullBytesOut\":null,\"nullTextTo\":null,\"literalNullText\":\"null\",\"after\":42}",
                    out.toString());
            new JSONWire(out).getValueIn().marshallable(w -> {
                assertNull(w.read("nullTypedBytes").bytes());
                assertNull(w.read("nullPlainBytes").bytes());
                assertNull(w.read("nullStore").bytes());
                w.read("nullBytesOut").bytes(targetOut);
                assertEquals(0, targetOut.readRemaining());
                assertNull(w.read("nullTextTo").textTo(targetBytes));
                assertArrayEquals("null".getBytes(StandardCharsets.US_ASCII), w.read("literalNullText").bytes());
                assertEquals(42, w.read("after").int32());
            });
        } finally {
            targetBytes.releaseLast();
            targetOut.releaseLast();
            out.releaseLast();
        }
    }

    @Test
    void dtoBytesFieldsPreserveNullVersusLiteralNullInBothJsonBinaryModes() {
        for (boolean tag : new boolean[]{false, true}) {
            Bytes<?> out = Bytes.allocateElasticOnHeap();
            NullableBytesDto src = new NullableBytesDto();
            src.nullField = null;
            src.literalNullField = Bytes.from("null");
            src.binaryField = Bytes.wrapForRead(tag ? new byte[]{1, 2, 3, -1} : "AB".getBytes(StandardCharsets.US_ASCII));
            src.after = 57;
            Bytes<?> preexisting = Bytes.from("preexisting");
            NullableBytesDto dst = new NullableBytesDto();
            dst.nullField = preexisting;
            try {
                JSONWire writer = new JSONWire(out).tagBinary(tag);
                try (DocumentContext dc = writer.writingDocument(false)) {
                    src.writeMarshallable(dc.wire());
                }
                try (DocumentContext dc = new JSONWire(out).readingDocument()) {
                    dst.readMarshallable(dc.wire());
                }
                assertNull(dst.nullField);
                assertNotNull(dst.literalNullField);
                assertArrayEquals("null".getBytes(StandardCharsets.US_ASCII), dst.literalNullField.toByteArray());
                assertNotNull(dst.binaryField);
                assertArrayEquals(tag ? new byte[]{1, 2, 3, -1} : "AB".getBytes(StandardCharsets.US_ASCII),
                        dst.binaryField.toByteArray());
                assertEquals(57, dst.after);
            } finally {
                if (dst.literalNullField != null)
                    dst.literalNullField.releaseLast();
                if (dst.binaryField != null)
                    dst.binaryField.releaseLast();
                preexisting.releaseLast();
                src.literalNullField.releaseLast();
                src.binaryField.releaseLast();
                out.releaseLast();
            }
        }
    }
}
