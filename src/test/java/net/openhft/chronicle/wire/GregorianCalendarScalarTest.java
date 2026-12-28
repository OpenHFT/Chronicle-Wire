/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GregorianCalendarScalarTest {

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "BINARY"})
    void oldCivilDateChangesAtTheSameInstant(WireType type) {
        GregorianCalendar input = new GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US);
        input.clear();
        input.set(1500, Calendar.MARCH, 1);
        GregorianCalendar copy = roundTrip(type, input);

        assertEquals(input.getTimeInMillis(), copy.getTimeInMillis());
        assertEquals("UTC", copy.getTimeZone().getID());
        assertEquals(Long.MIN_VALUE, copy.getGregorianChange().getTime());
        assertEquals(1500, copy.get(Calendar.YEAR));
        assertEquals(Calendar.MARCH, copy.get(Calendar.MONTH));
        assertEquals(11, copy.get(Calendar.DAY_OF_MONTH));
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "BINARY"})
    void regionalZoneSurvivesCustomWeekRulesAndLeniency(WireType type) {
        GregorianCalendar input = new GregorianCalendar(TimeZone.getTimeZone("Europe/London"), Locale.UK);
        input.clear();
        input.set(2026, Calendar.JULY, 12, 13, 45, 36);
        input.setFirstDayOfWeek(Calendar.SATURDAY);
        input.setMinimalDaysInFirstWeek(3);
        input.setLenient(false);
        GregorianCalendar copy = roundTrip(type, input);

        assertEquals(input.getTimeInMillis(), copy.getTimeInMillis());
        assertEquals("Europe/London", copy.getTimeZone().getID());
        assertEquals(Calendar.MONDAY, copy.getFirstDayOfWeek());
        assertEquals(4, copy.getMinimalDaysInFirstWeek());
        assertTrue(copy.isLenient());
    }

    private static GregorianCalendar roundTrip(WireType type, GregorianCalendar input) {
        Bytes<?> output = Bytes.allocateElasticOnHeap();
        try {
            Wire writer = type.apply(output);
            writer.write("date").object(input);
            writer.write("after").int32(37);
            Bytes<?> data = Bytes.wrapForRead(output.toByteArray());
            try {
                Wire reader = type.apply(data);
                GregorianCalendar restored = reader.read("date").object(GregorianCalendar.class);
                assertEquals(37, reader.read("after").int32());
                return restored;
            } finally {
                data.releaseLast();
            }
        } finally {
            output.releaseLast();
        }
    }
}
