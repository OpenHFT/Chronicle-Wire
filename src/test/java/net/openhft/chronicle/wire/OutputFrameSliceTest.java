/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OutputFrameSliceTest {
    @Test
    void emitsOnlyTheReadableBytesAndPreservesTheCursor() throws IOException {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        WireToOutputStream frames = new WireToOutputStream(WireType.BINARY, sink);
        Bytes<?> bytes = frames.getWire().bytes();
        try {
            bytes.write(new byte[]{1, 2, 3, 4, 5});
            bytes.readSkip(2);
            bytes.readLimit(4);
            frames.flush();
            assertArrayEquals(new byte[]{0, 0, 0, 2, 3, 4}, sink.toByteArray());
            assertEquals(2, bytes.readPosition());
            assertEquals(4, bytes.readLimit());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void callerCanFlushTheDestinationAfterAnEmptyAndAFullFrame() throws IOException {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        BufferedOutputStream destination = new BufferedOutputStream(sink);
        WireToOutputStream frames = new WireToOutputStream(WireType.BINARY, destination);
        Bytes<?> bytes = frames.getWire().bytes();
        try {
            frames.flush();
            frames.getWire().bytes().writeByte((byte) 7);
            frames.flush();
            assertEquals(0, sink.size());
            destination.flush();
            assertArrayEquals(new byte[]{0, 0, 0, 0, 0, 0, 0, 1, 7}, sink.toByteArray());
        } finally {
            bytes.releaseLast();
        }
    }
}
