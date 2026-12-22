/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Checks the timestamp comment written by {@link YamlWireOut} when {@code addTimeStamps(true)} is set.
 */
public class YamlWireOutTimeStampTest extends WireTestCommon {

    private static String yamlComment(long value) {
        YamlWire wire = new YamlWire(Bytes.allocateElasticOnHeap());
        wire.addTimeStamps(true);
        wire.write("ts").int64(value);
        return comment(wire.bytes().toString());
    }

    private static String textComment(long value) {
        TextWire wire = new TextWire(Bytes.allocateElasticOnHeap());
        wire.addTimeStamps(true);
        wire.write("ts").int64(value);
        return comment(wire.bytes().toString());
    }

    private static String comment(String text) {
        int hash = text.indexOf("# ");
        return hash < 0 ? null : text.substring(hash + 2).trim();
    }

    @Test
    public void nanosecondTimestampCommentHasNineFractionDigits() {
        assertEquals("20231114T22:13:20.123456789", yamlComment(1_700_000_000_123_456_789L));
        assertEquals("20231114T22:13:20.123456789", textComment(1_700_000_000_123_456_789L));
    }

    @Test
    public void nanosecondTimestampCommentKeepsLeadingZerosOfSubMillis() {
        assertEquals("20231114T22:13:20.123000001", yamlComment(1_700_000_000_123_000_001L));
        assertEquals("20231114T22:13:20.123000001", textComment(1_700_000_000_123_000_001L));
    }

    @Test
    public void nanosecondTimestampCommentWithAllNines() {
        assertEquals("20231114T22:13:20.123999999", yamlComment(1_700_000_000_123_999_999L));
        assertEquals("20231114T22:13:20.123999999", textComment(1_700_000_000_123_999_999L));
    }

    @Test
    public void millisecondTimestampCommentUnchanged() {
        assertEquals("20231114T22:13:20.123", yamlComment(1_700_000_000_123L));
        assertEquals("20231114T22:13:20.123", textComment(1_700_000_000_123L));
    }
}
