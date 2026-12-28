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
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Quotes doubled inside a quoted field, embedded line breaks and blank lines leave later records aligned.
 */
class CsvDoubledQuotesTest extends WireTestCommon {
    private static final String[] NEWLINES = {"\n", "\r\n"};

    @Test
    void doubledQuoteInTheFirstColumn() {
        for (String nl : NEWLINES)
            assertRows("k,v" + nl + "\"a\"\"b\",1" + nl + "c,2" + nl, "a\"b|1", "c|2");
    }

    @Test
    void doubledQuoteInTheLastColumn() {
        for (String nl : NEWLINES)
            assertRows("k,v" + nl + "a,\"p\"\"q\"" + nl + "c,2" + nl, "a|p\"q", "c|2");
    }

    @Test
    void doubledQuoteInTheHeader() {
        for (String nl : NEWLINES)
            assertRows("\"5\"\" pipe\",\"6\"\"\"" + nl + "a,1" + nl, "a|1");
    }

    @Test
    void doubledQuotesAtTheEdgesOfAField() {
        assertRows("k,v\n\"\"\"\",\"\"\"x\"\"\"\n\"\"\"\"\"\",\"\"\nc,\"2\"\"\"",
                "\"|\"x\"", "\"\"|", "c|2\"");
    }

    @Test
    void doubledQuoteBesideSeparatorsAndMultibyteText() {
        assertRows("k,v\n\"caf\u00e9 \"\",\"\" \u20ac\",\"x\"\",\"\n\u00e9,2\n",
                "caf\u00e9 \",\" \u20ac|x\",", "\u00e9|2");
    }

    @Test
    void doubledSingleQuotesInASingleQuotedField() {
        assertRows("k,v\n'it''s',1\nc,'2'''\n", "it's|1", "c|2'");
    }

    @Test
    void backslashEscapesInsideQuotesAreStillDecoded() {
        assertRows("k,v\n\"a\\\"b\\\\\",1\n\"c\"\"\\t\"\"d\",2\n", "a\"b\\|1", "c\"\t\"d|2");
    }

    @Test
    void eightBitAndBytesDestinations() {
        Bytes<?> input = Bytes.allocateElasticOnHeap();
        Bytes<?> value = Bytes.allocateElasticOnHeap();
        try {
            input.append8bit("k,v\n\"caf\u00e9 \"\"x\"\"\",1\n\"p\"\"q\",2\n");
            CSVWire wire = new CSVWire(input, true);
            assertEquals("caf\u00e9 \"x\"", wire.getValueIn().text());
            assertEquals("1", wire.getValueIn().text());
            wire.getValueIn().textTo(value);
            assertEquals("p\"q", value.toString());
            assertEquals("2", wire.getValueIn().text());
            assertFalse(wire.hasMore());
        } finally {
            input.releaseLast();
            value.releaseLast();
        }
    }

    /**
     * The rows JLBHResultSerializer writes for probe names that need quoting, including its trailing commas.
     */
    @Test
    void exportedProbeNames() {
        String csv = ",50th p-le,Worst,\nendToEnd,100,600,\n\"say \"\"hi\"\"\",200,700,\n"
                + "\"read, decode\",300,800,\n\"two\nlines\",400,900,\n";
        CSVWire wire = CSVWire.from(csv);
        try {
            List<String> rows = new ArrayList<>();
            while (wire.getValueIn().hasNext()) {
                ValueIn in = wire.getValueIn();
                rows.add(in.text() + "|" + in.int64() + "|" + in.int64());
            }
            assertEquals(Arrays.asList("endToEnd|100|600", "say \"hi\"|200|700",
                    "read, decode|300|800", "two\nlines|400|900"), rows);
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void lineBreakInAQuotedFieldStaysInsideItsRecord() {
        for (String nl : NEWLINES) {
            CSVWire wire = CSVWire.from("k,v" + nl + "\"x" + nl + "\"\"y\",\"1" + nl + "2\"" + nl + "c,3" + nl);
            List<String> rows = new ArrayList<>();
            try {
                while (wire.getValueIn().hasNext())
                    wire.getValueIn().marshallable(w -> rows.add(w.read("k").text() + "|" + w.read("v").text()));
                assertEquals(Arrays.asList("x" + nl + "\"y|1" + nl + "2", "c|3"), rows);
            } finally {
                wire.bytes().releaseLast();
            }
        }
    }

    @Test
    void anUnterminatedQuoteDoesNotExtendTheRecord() {
        CSVWire wire = CSVWire.from("k,v\nx,\"1\nc,3\n");
        List<String> rows = new ArrayList<>();
        try {
            while (wire.getValueIn().hasNext())
                wire.getValueIn().marshallable(w -> rows.add(w.read("k").text() + "|" + w.read("v").text()));
            assertEquals(Arrays.asList("x|1", "c|3"), rows);
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void blankLinesAreNotRecords() {
        for (String nl : NEWLINES)
            assertRows("k,v" + nl + nl + "a,1" + nl + nl + "  " + nl + "b,2" + nl + "\"c\",\"3\"" + nl + nl,
                    "a|1", "b|2", "c|3");
    }

    @Test
    void anEmptyLastColumnIsNotABlankLine() {
        for (String nl : NEWLINES) {
            CSVWire wire = CSVWire.from("k,v" + nl + "a," + nl + "b,2" + nl);
            try {
                assertTrue(wire.hasMore());
                assertEquals("a", wire.getValueIn().text());
                assertTrue(wire.hasMore());
                assertEquals("", wire.getValueIn().text());
                assertTrue(wire.hasMore());
                assertEquals("b", wire.getValueIn().text());
                assertEquals("2", wire.getValueIn().text());
                assertFalse(wire.hasMore());
            } finally {
                wire.bytes().releaseLast();
            }
        }
    }

    @Test
    void theFinalCharacterOfAnUnterminatedLastRowIsConsumedOnce() {
        for (String last : new String[]{"x#", "x:", "x}", "x]"})
            assertRows("k,v\na," + last, "a|" + last);
    }

    /**
     * Compares CSVWire with records written by an independent RFC 4180 writer.
     */
    @Test
    void generatedRecordsAreRecoveredOnceInOrder() {
        Random random = new Random(114);
        String alphabet = "ab ,\"\n\r#:]}\u00e9\u20ac'";
        for (int run = 0; run < 5000; run++) {
            String nl = NEWLINES[run & 1];
            StringBuilder csv = new StringBuilder("k,v").append(nl);
            List<String> expected = new ArrayList<>();
            int rows = 1 + random.nextInt(4);
            for (int r = 0; r < rows; r++) {
                String[] cells = new String[2];
                for (int c = 0; c < 2; c++) {
                    StringBuilder cell = new StringBuilder();
                    for (int n = random.nextInt(6); n > 0; n--)
                        cell.append(alphabet.charAt(random.nextInt(alphabet.length())));
                    cells[c] = cell.toString();
                }
                expected.add(cells[0] + "|" + cells[1]);
                csv.append(rfc4180(cells[0])).append(',').append(rfc4180(cells[1]));
                if (r < rows - 1 || random.nextBoolean())
                    csv.append(nl);
            }
            assertEquals(expected, rows(csv.toString()), csv::toString);
            assertEquals(expected, rowsAsMarshallables(csv.toString()), csv::toString);
        }
    }

    // Quote what RFC 4180 requires, plus text that CSVWire trims or reads as a comment or quote when bare.
    private static String rfc4180(String cell) {
        boolean plain = cell.equals(cell.trim()) && !cell.startsWith("#") && !cell.startsWith("'")
                && cell.indexOf(',') < 0 && cell.indexOf('"') < 0 && cell.indexOf('\n') < 0 && cell.indexOf('\r') < 0;
        return plain && !cell.isEmpty() ? cell : '"' + cell.replace("\"", "\"\"") + '"';
    }

    // CSVWire.from(String) stores ISO-8859-1, so encode the text as the UTF-8 this wire reads.
    private static CSVWire utf8(String csv) {
        return new CSVWire(Bytes.wrapForRead(csv.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<String> rowsAsMarshallables(String csv) {
        CSVWire wire = utf8(csv);
        List<String> rows = new ArrayList<>();
        try {
            while (wire.getValueIn().hasNext())
                wire.getValueIn().marshallable(w -> rows.add(w.read("k").text() + "|" + w.read("v").text()));
            return rows;
        } finally {
            wire.bytes().releaseLast();
        }
    }

    private static void assertRows(String csv, String... expected) {
        assertEquals(Arrays.asList(expected), rows(csv), csv);
        assertEquals(Arrays.asList(expected), rowsAsMarshallables(csv), csv);
        Bytes<?> direct = Bytes.allocateElasticDirect();
        try {
            direct.write(csv.getBytes(StandardCharsets.UTF_8));
            assertEquals(Arrays.asList(expected), rows(new CSVWire(direct)), csv);
        } finally {
            direct.releaseLast();
        }
    }

    private static List<String> rows(String csv) {
        CSVWire wire = utf8(csv);
        try {
            return rows(wire);
        } finally {
            wire.bytes().releaseLast();
        }
    }

    private static List<String> rows(CSVWire wire) {
        List<String> rows = new ArrayList<>();
        // A misread record can leave the cursor in place, so bound the number of records.
        while (wire.hasMore() && rows.size() < 20) {
            StringBuilder key = new StringBuilder();
            String value = wire.readEventName(key).text();
            rows.add(key + "|" + value);
        }
        return rows;
    }
}
