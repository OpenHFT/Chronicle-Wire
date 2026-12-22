/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Implementation of {@link LongConverter} for converting durations represented as nanoseconds.
 * This class operates on long values, converting them to and from Java's {@link Duration}.
 */
public class NanoDurationLongConverter implements LongConverter {

    private static final boolean NEGATIVE_ZERO_PARSE_BUG = !Duration.parse("PT-0.1S").isNegative();
    private static final Pattern NEGATIVE_ZERO_SECONDS = Pattern.compile("-0+[.,][0-9]{1,9}[sS]$");

    static Duration parseDuration(CharSequence text) {
        Duration value = Duration.parse(text);
        // Older JDKs lose the sign of the fractional part when the seconds component is -0.
        if (NEGATIVE_ZERO_PARSE_BUG && value.getNano() != 0 && NEGATIVE_ZERO_SECONDS.matcher(text).find()) {
            if (text.charAt(0) == '-')
                return value.plusNanos(2L * (1_000_000_000L - value.getNano()));
            return value.minusNanos(2L * value.getNano());
        }
        return value;
    }

    static long parseUnits(CharSequence text, int nanosPerUnit, String unit) {
        Duration duration = parseDuration(text);
        long seconds = duration.getSeconds();
        long fraction = duration.getNano() / nanosPerUnit;
        long unitsPerSecond = 1_000_000_000L / nanosPerUnit;
        try {
            // A negative duration stores a negative second count and a non-negative fraction.
            // Move the multiplication towards zero so Long.MIN_VALUE can be reconstructed.
            if (seconds < 0 && fraction > 0)
                return Math.addExact(Math.multiplyExact(seconds + 1, unitsPerSecond), fraction - unitsPerSecond);
            return Math.addExact(Math.multiplyExact(seconds, unitsPerSecond), fraction);
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Duration " + text + " is out of range for " + unit, overflow);
        }
    }

    /**
     * Parse a duration in ISO-8601 format and return the equivalent value in nanoseconds.
     *
     * @param text The character sequence representing a duration in ISO-8601 format (e.g., "PT20.345S") to be parsed into total nanoseconds.
     * @return the parsed duration as a long value in nanoseconds
     * @throws java.time.format.DateTimeParseException if the text cannot be represented as a Java duration
     * @throws IllegalArgumentException if the duration does not fit in a long in nanoseconds
     */
    @Override
    public long parse(CharSequence text) {
        return parseUnits(text, 1, "nanoseconds");
    }

    /**
     * Convert a number of nanoseconds to a {@link Duration}.
     *
     * @param value The duration expressed as a total number of nanoseconds.
     * @return a {@link Duration} representing the same duration
     */
    private Duration duration(long value) {
        return Duration.ofSeconds(value / 1_000_000_000L,
                value % 1_000_000_000L);
    }

    /**
     * Append the ISO-8601 form of the given duration to the supplied {@link StringBuilder}.
     *
     * @param text The {@link StringBuilder} to which the ISO-8601 string representation of the duration {@code value} will be appended.
     * @param value The duration, expressed as a total number of nanoseconds, to be formatted and appended.
     */
    @Override
    public void append(StringBuilder text, long value) {
        text.append(duration(value));
    }

    /**
     * Append the ISO-8601 form of the given duration to the supplied {@link Bytes}.
     *
     * @param bytes The {@link net.openhft.chronicle.bytes.Bytes} instance to which the ISO-8601 string representation of the duration {@code value} will be appended.
     * @param value The duration, expressed as a total number of nanoseconds, to be formatted and appended.
     */
    @Override
    public void append(Bytes<?> bytes, long value) {
        bytes.append(duration(value).toString());
    }
}
