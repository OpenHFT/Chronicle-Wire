/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CsvFieldSeparatorsTest extends WireTestCommon {
    @Test
    void quotedAndSpacePaddedNumbersReachTheNextColumn() {
        for (String first : new String[]{"\"1\"", "\"1\" ", "1 "}) {
            CSVWire wire = CSVWire.from("a,b\n" + first + ",2\n");
            try {
                assertEquals(1, wire.getValueIn().int64());
                assertEquals(2, wire.getValueIn().int64());
            } finally {
                wire.bytes().releaseLast();
            }
        }
    }

    @Test
    void twoRowsKeepQuotedTextAndTheFinalByteWithoutANewline() {
        for (String newline : new String[]{"\n", "\r\n"}) {
            CSVWire wire = CSVWire.from("a,b" + newline + "'a',b" + newline + "\"#x\" ,last");
            List<String> rows = new ArrayList<>();
            try {
                for (int i = 0; i < 2; i++) {
                    wire.consumePaddingStart();
                    wire.getValueIn().marshallable(w -> rows.add(w.read("a").text() + "|" + w.read("b").text()));
                }
                assertEquals(Arrays.asList("a|b", "#x|last"), rows);
                assertEquals(0, wire.bytes().readRemaining());
            } finally {
                wire.bytes().releaseLast();
            }
        }
    }

    @Test
    void twoNumericRecordsPreserveTheFinalDigit() {
        CSVWire wire = CSVWire.from("a,b\r\n\"1\" ,20\r\n3 ,45");
        List<Long> values = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                wire.consumePaddingStart();
                wire.getValueIn().marshallable(w -> {
                    values.add(w.read("a").int64());
                    values.add(w.read("b").int64());
                });
            }
            assertEquals(Arrays.asList(1L, 20L, 3L, 45L), values);
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void quotedTextPreservesTheFollowingEmptyColumn() {
        CSVWire wire = CSVWire.from("a,b,c\n\"a,b\" ,,c\n");
        try {
            assertEquals("a,b", wire.getValueIn().text());
            assertEquals("", wire.getValueIn().text());
            assertEquals("c", wire.getValueIn().text());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void consecutiveSeparatorsKeepTheEmptyColumn() {
        CSVWire wire = CSVWire.from("a,b,c\n1,,3\n");
        try {
            ValueIn in = wire.getValueIn();
            assertEquals(1, in.int64());
            assertEquals(0, in.int64());
            assertEquals(3, in.int64());
        } finally {
            wire.bytes().releaseLast();
        }
    }
}
