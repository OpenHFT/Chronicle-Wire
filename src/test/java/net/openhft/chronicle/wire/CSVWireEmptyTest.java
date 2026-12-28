/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A {@link CSVWire} over empty bytes can be created and reports no records.
 */
class CSVWireEmptyTest {

    @Test
    void fromEmptyStringHasNoRecords() {
        CSVWire wire = CSVWire.from("");
        try {
            assertFalse(wire.hasMore());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void emptyFileHasNoRecords(@TempDir Path dir) throws IOException {
        Path path = Files.createFile(dir.resolve("empty.csv"));
        CSVWire wire = CSVWire.fromFile(path.toString());
        try {
            assertFalse(wire.hasMore());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void wireTypeCsvOverEmptyBytes() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.CSV.apply(bytes);
            assertFalse(wire.hasMore());
            assertEquals(0, bytes.readPosition());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void emptyWireCanBeWrittenTo() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.CSV.apply(bytes);
            wire.write("name").text("x");
            assertTrue(bytes.readRemaining() > 0);
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void headerOnlyWithoutNewlineHasNoRecords() {
        CSVWire wire = CSVWire.from("h1,h2");
        try {
            assertFalse(wire.hasMore());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void headerThenRecordStillReads() {
        CSVWire wire = CSVWire.from("h1,h2\na,b\n");
        try {
            StringBuilder first = new StringBuilder();
            assertEquals("b", wire.readEventName(first).text());
            assertEquals("a", first.toString());
        } finally {
            wire.bytes().releaseLast();
        }
    }
}
