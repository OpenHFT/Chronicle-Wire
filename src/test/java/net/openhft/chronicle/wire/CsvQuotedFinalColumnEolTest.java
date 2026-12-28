/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CsvQuotedFinalColumnEolTest extends WireTestCommon {

    @SuppressWarnings("unchecked")
    private static List<String> headerOf(CSVWire wire) throws Exception {
        Field hf = CSVWire.class.getDeclaredField("header");
        hf.setAccessible(true);
        return new ArrayList<>((List<String>) hf.get(wire));
    }

    private static List<String> readRows(CSVWire wire) {
        List<String> rows = new ArrayList<>();
        while (wire.hasMore()) {
            StringBuilder key = new StringBuilder();
            String val = wire.readEventName(key).text();
            rows.add(key + "=" + val);
        }
        return rows;
    }

    @Test
    void quotedLastHeaderColumnWithCrlfHasNoTrailingEmptyColumn() throws Exception {
        CSVWire wire = CSVWire.from("\"# desk\",\"note,with,comma\"\r\n\"# Tokyo\",7\r\n");
        try {
            assertEquals(Arrays.asList("# desk", "note,with,comma"), headerOf(wire));
            assertEquals(Arrays.asList("# Tokyo=7"), readRows(wire));
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void quotedLastHeaderColumnWithLfHasNoTrailingEmptyColumn() throws Exception {
        CSVWire wire = CSVWire.from("\"# desk\",\"qty\"\n\"# Tokyo\",7\n");
        try {
            assertEquals(Arrays.asList("# desk", "qty"), headerOf(wire));
            assertEquals(Arrays.asList("# Tokyo=7"), readRows(wire));
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void quotedLastRowColumnWithCrlfHasNoPhantomRow() throws Exception {
        CSVWire wire = CSVWire.from("desk,note\r\n\"# Tokyo\",\"a,b\"\r\n");
        try {
            assertEquals(Arrays.asList("desk", "note"), headerOf(wire));
            assertEquals(Arrays.asList("# Tokyo=a,b"), readRows(wire));
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void quotedLastHeaderAndRowWithSingleQuotesAndTrailingWhitespace() throws Exception {
        CSVWire wire = CSVWire.from("'# desk','note' \r\n'# Tokyo','a,b' \n'# Oslo','c'\r\n");
        try {
            assertEquals(Arrays.asList("# desk", "note"), headerOf(wire));
            assertEquals(Arrays.asList("# Tokyo=a,b", "# Oslo=c"), readRows(wire));
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void quotedFinalHeaderFollowedByCommentStillSkipsComment() throws Exception {
        CSVWire wire = CSVWire.from("\"# desk\",\"qty\"\r\n# comment\r\n\"# Tokyo\",7\r\n");
        try {
            assertEquals(Arrays.asList("# desk", "qty"), headerOf(wire));
            assertEquals(Arrays.asList("# Tokyo=7"), readRows(wire));
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void quotedColumnFollowedByExplicitTrailingCommaPreservesEmptyColumn() throws Exception {
        CSVWire wire = CSVWire.from("\"a\",\"b\",\n1,2,3\n");
        try {
            assertEquals(Arrays.asList("a", "b", ""), headerOf(wire));
        } finally {
            wire.bytes().releaseLast();
        }
    }
}
