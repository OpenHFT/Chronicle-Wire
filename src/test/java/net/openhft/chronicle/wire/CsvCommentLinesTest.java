/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CsvCommentLinesTest {
    @Test
    void commentsBeforeTheHeaderAndBetweenRowsPreserveQuotedLiterals() {
        for (String newline : new String[]{"\n", "\r\n"}) {
            String input = String.join(newline, "# weekly report", "\"# desk\",qty", "#Tokyo,7",
                    "# Tokyo,8", "\"# Tokyo\",9", "# another\tupdate", "Paris,11", "# end");
            assertEquals(Arrays.asList("#Tokyo=7", "# Tokyo=9", "Paris=11"), rows(input));
        }
    }

    @Test
    void aCommentOnlyFileHasNoData() {
        assertTrue(rows("# one comment").isEmpty());
    }

    @Test
    void indentedCommentsAndLiteralHashes() {
        assertEquals(Arrays.asList("#=2", "Madrid=# literal"),
                rows("#desk,qty\n  # Tokyo,1\n#,2\nMadrid,# literal"));
    }

    @Test
    void listenerReceivesOnlyMarkedLinesOnceAcrossRecordIterators() {
        for (String path : Arrays.asList("hasMore", "padding", "hasNext")) {
            String data = "# header comment\r\nname,qty\r\n \t#\t first\tpart\r\n#Tokyo,1\r\n"
                    + "  #  second\r\n\"# quoted\",2\r\nMadrid,# ordinary\r\n# \r\n# end";
            CSVWire wire = CSVWire.from(data);
            List<String> comments = new ArrayList<>();
            List<String> records = new ArrayList<>();
            wire.commentListener(c -> comments.add(c.toString()));
            try {
                while (available(wire, path)) {
                    assertTrue(available(wire, path));
                    StringBuilder key = new StringBuilder();
                    records.add(keyValue(wire, key));
                }
                assertFalse(available(wire, path));
                assertEquals(Arrays.asList("#Tokyo=1", "# quoted=2", "Madrid=# ordinary"), records);
                assertEquals(Arrays.asList("first\tpart", "second", "", "end"), comments);
            } finally {
                wire.bytes().releaseLast();
            }
        }
    }

    private static boolean available(CSVWire wire, String path) {
        if ("hasNext".equals(path))
            return wire.getValueIn().hasNext();
        if ("padding".equals(path))
            wire.consumePaddingStart();
        return wire.hasMore();
    }

    private static String keyValue(CSVWire wire, StringBuilder key) {
        String value = wire.readEventName(key).text();
        return key + "=" + value;
    }

    @Test
    void writeCommentRoundTripsThroughTheListenerAndExplicitReader() {
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        try {
            CSVWire writer = new CSVWire(out);
            out.append("name,qty\n");
            writer.writeComment("café");
            writer.writeComment("second");
            out.append("Oslo,1\n");
            String data = new String(out.toByteArray(), StandardCharsets.UTF_8);
            assertEquals("name,qty\n# café\n# second\nOslo,1\n", data);
            CSVWire reader = new CSVWire(out);
            List<String> comments = new ArrayList<>();
            reader.commentListener(c -> comments.add(c.toString()));
            StringBuilder first = new StringBuilder();
            reader.readComment(first);
            assertEquals("café", first.toString());
            assertTrue(reader.hasMore());
            assertEquals(Arrays.asList("second"), comments);
            long position = out.readPosition();
            reader.readComment(first);
            assertEquals("", first.toString());
            assertEquals(position, out.readPosition());
            assertEquals("Oslo=1", keyValue(reader, new StringBuilder()));
        } finally {
            out.releaseLast();
        }
    }

    @Test
    void eightBitCommentsDeliverLatin1AndRetainTrailingSpaces() {
        Bytes<?> input = Bytes.allocateElasticOnHeap();
        try {
            input.append8bit("name,qty\n\t #\t café  \nOslo,1\n");
            CSVWire reader = new CSVWire(input, true);
            List<String> comments = new ArrayList<>();
            reader.commentListener(text -> comments.add(text.toString()));
            assertTrue(reader.hasMore());
            assertEquals(Arrays.asList("café  "), comments);
            assertEquals("Oslo=1", keyValue(reader, new StringBuilder()));
        } finally {
            input.releaseLast();
        }
    }

    @Test
    void finalHashInAnUnquotedValueLeavesTheCursorAtEnd() {
        CSVWire wire = CSVWire.from("name,qty\nOslo,#");
        try {
            assertTrue(wire.hasMore());
            assertEquals("Oslo=#", keyValue(wire, new StringBuilder()));
            assertEquals(0, wire.bytes().readRemaining());
            assertFalse(wire.hasMore());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    private static List<String> rows(String input) {
        CSVWire wire = CSVWire.from(input);
        List<String> result = new ArrayList<>();
        try {
            while (wire.hasMore()) {
                long before = wire.bytes().readPosition();
                StringBuilder name = new StringBuilder();
                String value = wire.readEventName(name).text();
                assertTrue(wire.bytes().readPosition() > before);
                result.add(name + "=" + value);
            }
            return result;
        } finally {
            wire.bytes().releaseLast();
        }
    }
}
