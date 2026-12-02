/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Regression tests for the format sniffing in {@link ReadAnyWire}: short messages, UTF-8 text,
 * fieldless binary and framed documents.
 */
public class ReadAnyWireSniffTest extends WireTestCommon {

    private static Bytes<?> utf8(String text) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        bytes.appendUtf8(text);
        return bytes;
    }

    private static WireType typeOf(Wire wire) {
        return ((ReadAnyWire) wire).underlyingType().get();
    }

    @Test
    public void anEmptyBufferCanBeObtainedClearedAndResetBeforeDetection() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        try {
            ReadAnyWire reader = new ReadAnyWire(bytes);
            assertSame(bytes, reader.bytes());
            reader.clear();
            reader.reset();
            assertNull(typeOf(reader));
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void obtainingTheFirstBytesOfAFrameDoesNotSelectItsParser() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(256);
        String value = repeat('x', 150);
        try {
            WireType.TEXT.apply(bytes).writeDocument(false, w -> w.write("trade").text(value));
            long end = bytes.readLimit();
            bytes.readLimit(4);
            ReadAnyWire reader = new ReadAnyWire(bytes);
            assertEquals(4, reader.bytes().readRemaining());
            bytes.readLimit(end);
            try (DocumentContext d = reader.readingDocument()) {
                assertTrue(d.isPresent());
                assertEquals(value, d.wire().read("trade").text());
            }
            assertEquals(WireType.TEXT, typeOf(reader));
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void aNamedBinaryEventRetainsItsWireTypeAndValue() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(128);
        try {
            WireType.BINARY.apply(bytes).writeDocument(false, w -> w.writeEventName("trade").text("abc"));
            ReadAnyWire reader = new ReadAnyWire(bytes);
            try (DocumentContext d = reader.readingDocument()) {
                StringBuilder name = new StringBuilder();
                assertEquals("abc", d.wire().readEventName(name).text());
                assertEquals("trade", name.toString());
            }
            assertEquals(WireType.BINARY, typeOf(reader));
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void anIntegerBinaryEventRetainsItsKeyAndValue() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(128);
        try {
            WireType.BINARY.apply(bytes).writeDocument(false, w -> w.writeEvent(Integer.class, 17).text("abc"));
            ReadAnyWire reader = new ReadAnyWire(bytes);
            try (DocumentContext d = reader.readingDocument()) {
                assertEquals(Integer.valueOf(17), d.wire().readEvent(Integer.class));
                assertEquals("abc", d.wire().getValueIn().text());
            }
            assertEquals(WireType.BINARY, typeOf(reader));
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void aPartialFirstDocumentCanBePolledAgainAfterMoreBytesArrive() {
        pollFirstDocument(false);
    }

    @Test
    public void anAbsolutePollDetectsAtTheRequestedPositionAndRestoresTheCursor() {
        pollFirstDocument(true);
    }

    private void pollFirstDocument(boolean absolute) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(256);
        try {
            if (absolute)
                bytes.writeLong(0);
            long frame = bytes.writePosition();
            String value = repeat('x', 150);
            WireType.TEXT.apply(bytes).writeDocument(false, w -> w.write("trade").text(value));
            long end = bytes.readLimit();
            ReadAnyWire reader = new ReadAnyWire(bytes);
            for (int length : new int[]{0, 1, 4, 8}) {
                bytes.readLimit(frame + length);
                try (DocumentContext d = absolute ? reader.readingDocument(frame) : reader.readingDocument()) {
                    assertTrue(!d.isPresent());
                    assertNull(typeOf(reader));
                }
                assertEquals(0, bytes.readPosition());
            }
            bytes.readLimit(end);
            try (DocumentContext d = absolute ? reader.readingDocument(frame) : reader.readingDocument()) {
                assertTrue(d.isPresent());
                assertEquals(value, d.wire().read("trade").text());
            }
            assertEquals(WireType.TEXT, typeOf(reader));
            assertEquals(absolute ? 0 : end, bytes.readPosition());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void shortTextMessageIsReadable() {
        Bytes<?> bytes = utf8("a: 1\n");
        assertEquals(5, bytes.readRemaining());
        Wire wire = WireType.READ_ANY.apply(bytes);
        assertEquals(1, wire.read("a").int32());
        assertEquals(WireType.TEXT, typeOf(wire));
        bytes.releaseLast();
    }

    @Test
    public void shortBinaryMessageIsReadable() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        WireType.BINARY.apply(bytes).write("k").int32(5);
        assertTrue(bytes.readRemaining() < 8);
        Wire wire = WireType.READ_ANY.apply(bytes);
        assertEquals(5, wire.read("k").int32());
        assertEquals(WireType.BINARY, typeOf(wire));
        bytes.releaseLast();
    }

    @Test
    public void emptyInputIsRejectedClearly() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        Wire wire = WireType.READ_ANY.apply(bytes);
        try {
            wire.read("a");
            fail("expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("READ_ANY"));
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void utf8ValueIsDetectedAsText() {
        Bytes<?> bytes = utf8("n: Jos\u00e9\n");
        Wire wire = WireType.READ_ANY.apply(bytes);
        assertEquals("Jos\u00e9", wire.read("n").text());
        assertEquals(WireType.TEXT, typeOf(wire));
        bytes.releaseLast();
    }

    @Test
    public void utf8KeyIsDetectedAsText() {
        Bytes<?> bytes = utf8("\u00e9: 12345678\n");
        Wire wire = WireType.READ_ANY.apply(bytes);
        assertEquals(12345678L, wire.read("\u00e9").int64());
        assertEquals(WireType.TEXT, typeOf(wire));
        bytes.releaseLast();
    }

    @Test
    public void binaryWithFieldsIsDetectedAsBinary() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        WireType.BINARY.apply(bytes).write("k").int64(123456789012L);
        Wire wire = WireType.READ_ANY.apply(bytes);
        assertEquals(123456789012L, wire.read("k").int64());
        assertEquals(WireType.BINARY, typeOf(wire));
        bytes.releaseLast();
    }

    @Test
    public void fieldlessBinaryIsDetected() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        Wire out = WireType.FIELDLESS_BINARY.apply(bytes);
        out.write("k").int64(123456789012L);
        out.write("j").text("hello");
        Wire wire = WireType.READ_ANY.apply(bytes);
        assertEquals(123456789012L, wire.read("k").int64());
        assertEquals("hello", wire.read("j").text());
        assertEquals(WireType.FIELDLESS_BINARY, typeOf(wire));
        bytes.releaseLast();
    }

    @Test
    public void framedDocumentsAreDetectedFromTheirPayload() {
        // payload lengths chosen so the low byte of the header has its high bit set
        String longText = repeat('x', 150);
        for (WireType type : new WireType[]{WireType.TEXT, WireType.BINARY, WireType.FIELDLESS_BINARY}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap(256);
            try (DocumentContext dc = type.apply(bytes).writingDocument(false)) {
                dc.wire().write("msg").text(longText);
            }
            assertTrue(type + " header", (bytes.readUnsignedByte(0) & 0x80) != 0);
            ReadAnyWire wire = new ReadAnyWire(bytes);
            try (DocumentContext dc = wire.readingDocument()) {
                assertTrue(dc.isPresent());
                assertEquals(longText, dc.wire().read("msg").text());
            }
            assertEquals(type, wire.underlyingType().get());
            bytes.releaseLast();
        }
    }

    private static String repeat(char ch, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++)
            sb.append(ch);
        return sb.toString();
    }
}
