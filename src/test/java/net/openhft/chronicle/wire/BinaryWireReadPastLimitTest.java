/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import java.nio.BufferUnderflowException;

import static org.junit.Assert.*;

/**
 * A truncated binary message must not be completed with the bytes that lie beyond its readLimit,
 * such as a stale, longer message in a reused buffer or the next message in a queue.
 */
public class BinaryWireReadPastLimitTest extends WireTestCommon {

    private static final String STALE = "|password=hunter2;token=abcdef0123456789";

    /**
     * Writes {@code message}, then {@code stale} beyond it, and sets the readLimit to the end of {@code message}.
     */
    private static Bytes<?> truncated(byte[] message, String stale) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        bytes.write(message);
        long end = bytes.writePosition();
        bytes.append(stale);
        bytes.writePosition(end);
        return bytes;
    }

    @Test
    public void missingValueAtReadLimitDoesNotReadTheNextByte() {
        // field "k" whose value is missing; the stale byte after the limit is '*' (42)
        Bytes<?> bytes = truncated(new byte[]{(byte) 0xC1, 'k'}, "*SECRET");
        Wire wire = WireType.BINARY.apply(bytes);
        ValueIn in = wire.read("k");
        assertThrows(BufferUnderflowException.class, in::int64);
        assertTrue(bytes.readPosition() <= bytes.readLimit());
        bytes.releaseLast();
    }

    @Test
    public void missingValueAtEndOfWrappedArrayDoesNotReadPastTheArray() {
        Bytes<byte[]> bytes = Bytes.wrapForRead(new byte[]{(byte) 0xC1, 'k'});
        Wire wire = WireType.BINARY.apply(bytes);
        ValueIn in = wire.read("k");
        assertThrows(BufferUnderflowException.class, in::int64);
        assertEquals(2, bytes.readLimit());
        assertTrue(bytes.readPosition() <= bytes.readLimit());
    }

    @Test
    public void bytesWithDeclaredLengthBeyondReadLimitThrows() {
        // STRING_ANY declares 40 bytes, but only "abc" is present before the readLimit
        Bytes<?> bytes = truncated(new byte[]{(byte) 0xC1, 'k', (byte) 0xB8, 40, 'a', 'b', 'c'}, STALE);
        Wire wire = WireType.BINARY.apply(bytes);
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        ValueIn in = wire.read("k");
        assertThrows(BufferUnderflowException.class, () -> in.bytes(out));
        assertFalse(out.toString(), out.toString().contains("password"));
        assertEquals(7, bytes.readLimit());
        assertTrue(bytes.readPosition() <= bytes.readLimit());
        out.releaseLast();
        bytes.releaseLast();
    }

    @Test
    public void bytesOfTruncatedInt64Throws() {
        // INT64 with only 3 of its 8 bytes present
        Bytes<?> bytes = truncated(new byte[]{(byte) 0xC1, 'k', (byte) 0xA7, 1, 2, 3}, "SECRET!!");
        Wire wire = WireType.BINARY.apply(bytes);
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        ValueIn in = wire.read("k");
        assertThrows(BufferUnderflowException.class, () -> in.bytes(out));
        assertEquals(6, bytes.readLimit());
        assertTrue(bytes.readPosition() <= bytes.readLimit());
        out.releaseLast();
        bytes.releaseLast();
    }

    @Test
    public void skippingFieldWithMissingValueAtReadLimitTerminates() {
        // Field "k" has no value before readLimit; reading an unrelated field "other" skips "k"
        // through BinaryWire.read -> BinaryValueIn.consumeNext() and must terminate at readLimit
        // without consuming stale bytes beyond it.
        Bytes<?> bytes = truncated(new byte[]{(byte) 0xC1, 'k'}, "*SECRET");
        Wire wire = WireType.BINARY.apply(bytes);
        assertNull(wire.read("other").text());
        assertEquals(2, bytes.readLimit());
        assertEquals(2, bytes.readPosition());
        assertEquals(0, bytes.readRemaining());
        bytes.releaseLast();
    }

    @Test
    public void completeValuesStillReadUpToTheLimit() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap(64);
        Wire wire = WireType.BINARY.apply(bytes);
        wire.write("s").text("abc");
        wire.write("n").int64(1234567890123L);
        long end = bytes.writePosition();
        bytes.append(STALE);
        bytes.writePosition(end);

        Bytes<?> out = Bytes.allocateElasticOnHeap();
        wire.read("s").bytes(out);
        assertEquals("abc", out.toString());
        assertEquals(1234567890123L, wire.read("n").int64());
        assertEquals(end, bytes.readPosition());
        out.releaseLast();
        bytes.releaseLast();
    }
}
