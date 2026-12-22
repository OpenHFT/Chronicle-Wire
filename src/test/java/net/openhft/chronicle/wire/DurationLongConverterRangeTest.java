/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.jupiter.api.Test;

import java.time.format.DateTimeParseException;

import static org.junit.jupiter.api.Assertions.*;

class DurationLongConverterRangeTest {
    private final LongConverter nano = new NanoDurationLongConverter();
    private final LongConverter micro = new MicroDurationLongConverter();

    @Test
    void nanosecondOverflowIsRejectedInBothDirections() {
        assertThrows(IllegalArgumentException.class, () -> nano.parse("PT2562047H47M16.854775808S"));
        assertThrows(IllegalArgumentException.class, () -> nano.parse("PT-2562047H-47M-16.854775809S"));
    }

    @Test
    void microsecondOverflowIsRejectedInBothDirections() {
        assertThrows(IllegalArgumentException.class, () -> micro.parse("PT2562047788H54.775808S"));
        assertThrows(IllegalArgumentException.class, () -> micro.parse("PT-2562047788H-54.775809S"));
        assertThrows(IllegalArgumentException.class, () -> micro.parse("PT-2562047788H-54.775808001S"));
    }

    @Test
    void acceptsTheExactLimitsAndFloorsMicroseconds() {
        assertEquals(Long.MIN_VALUE, nano.parse("PT-2562047H-47M-16.854775808S"));
        assertEquals(Long.MAX_VALUE, nano.parse("PT2562047H47M16.854775807S"));
        assertEquals(Long.MIN_VALUE, micro.parse("PT-2562047788H-54.775808S"));
        assertEquals(Long.MAX_VALUE, micro.parse("PT2562047788H54.775807999S"));
        assertEquals(1, micro.parse("PT0.000001999S"));
        assertEquals(-2, micro.parse("-PT0.000001001S"));
        assertThrows(DateTimeParseException.class, () -> nano.parse("PT9223372036854775808S"));
        assertThrows(DateTimeParseException.class, () -> micro.parse("not a duration"));
    }

    @Test
    void preservesSignedFractionalSeconds() {
        assertEquals(-500_000_000L, nano.parse("PT-0.5S"));
        assertEquals(-500_000L, micro.parse("PT-0.5S"));
        assertEquals(59_750_000_000L, nano.parse("PT1M-0.25S"));
        assertEquals(-59_750_000_000L, nano.parse("-pt1m-00,25s"));
        assertEquals(-60_250_000L, micro.parse("PT-1M-0.25S"));
        assertEquals(1L, nano.parse("-PT-0.000000001S"));
        for (LongConverter converter : new LongConverter[]{nano, micro}) {
            for (long value : new long[]{Long.MIN_VALUE, -1, 0, 1, Long.MAX_VALUE})
                assertEquals(value, converter.parse(converter.asString(value)));
        }
    }
}
