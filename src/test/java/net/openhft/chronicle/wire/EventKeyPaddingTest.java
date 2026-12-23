/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventKeyPaddingTest {
    @Test
    void eventKeysIgnoreSeparatorSpacesAndKeepQuotedSpaces() {
        for (Class<?> type : new Class<?>[]{String.class, Object.class}) {
            Bytes<?> bytes = Bytes.from("desk   : 5\n\"desk  \": 7\n");
            try {
                Wire wire = WireType.TEXT.apply(bytes);
                assertEquals("desk", wire.readEvent(type));
                assertEquals(5, wire.getValueIn().int32());
                assertEquals("desk  ", wire.readEvent(type));
                assertEquals(7, wire.getValueIn().int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }
}
