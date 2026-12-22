/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Timestamp;
import java.text.ParseException;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class FormattedDateReadPolicyTest {
    @ParameterizedTest
    @ValueSource(strings = {"2023-02-30", "2023-1-1xx", "2023-01-01T24:00:00.000 GMT",
            "2023-01-01T01:00:60.000 GMT", "2023-01-01T00:00:00.1000000000 GMT",
            "2023-01-01T00:00:00.000 GMT trailing", "Mon Jan 1 00:00:00.0 GMT 2023"})
    void validatesCalendarAndConsumesTheWholeValueWhenEnabled(String text) {
        TextWire wire = TextWire.from("d: \"" + text + "\"");
        try {
            if (Jvm.getBoolean("wire.strictDateParsing")) {
                IORuntimeException failure = assertThrows(IORuntimeException.class,
                        () -> wire.read("d").object(Date.class));
                assertTrue(failure.getCause() instanceof ParseException);
            } else {
                assertNotNull(wire.read("d").object(Date.class));
            }
        } finally {
            wire.bytes().releaseLast();
        }
    }
    @ParameterizedTest
    @CsvSource({"1,100000000", "01,10000000", "001,1000000", "0001,100000",
            "00001,10000", "000001,1000", "0000001,100", "00000001,10", "000000001,1",
            "000123,123000", "123456,123456000", "999999,999999000", "123456789,123456789"})
    void readsFractionAndFollowingField(String digits, int nanos) {
        boolean strict = Jvm.getBoolean("wire.strictDateParsing");
        long epochSecondMillis = -1000L;
        long expectedMillis = epochSecondMillis + (strict ? nanos / 1_000_000 : Integer.parseInt(digits));
        for (Class<? extends Date> type : java.util.Arrays.asList(Date.class, java.sql.Date.class,
                java.sql.Time.class, Timestamp.class)) {
            TextWire wire = TextWire.from("d: \"1969-12-31T23:59:59." + digits + " GMT\"\nnext: 47");
            try {
                Date result = wire.read("d").object(type);
                assertEquals(expectedMillis, result.getTime(), type.getName());
                if (result instanceof Timestamp)
                    assertEquals(strict ? nanos : new Timestamp(expectedMillis).getNanos(),
                            ((Timestamp) result).getNanos());
                assertEquals(47, wire.read("next").int32());
            } finally {
                wire.bytes().releaseLast();
            }
        }
    }

    @EnabledIfSystemProperty(named = "wire.strictDateParsing", matches = "true")
    @ParameterizedTest
    @CsvSource({"1970-01-01T01:00:00.000123 GMT+01:00,123000", "1969-12-31T16:00:00.1 PST,100000000"})
    void appliesFractionAtTheParsedTimeZone(String text, int nanos) {
        TextWire wire = TextWire.from("d: \"" + text + "\"");
        try {
            Timestamp result = wire.read("d").object(Timestamp.class);
            assertEquals(nanos, result.getNanos());
            assertEquals(nanos / 1_000_000, result.getTime());
        } finally {
            wire.bytes().releaseLast();
        }
    }
}
