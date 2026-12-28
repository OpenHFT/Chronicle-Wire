/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReservedScalarIndicatorTest {
    @Test
    void reservedIndicatorReportsItsBytePosition() {
        for (char indicator : new char[]{'@', '`'}) {
            Bytes<?> bytes = Bytes.from("name: " + indicator + "desk\n");
            try {
                Wire wire = WireType.YAML_ONLY.apply(bytes);
                UnsupportedOperationException error = assertThrows(UnsupportedOperationException.class,
                        () -> readFieldText(wire, "name"));
                assertEquals("Reserved indicator '" + indicator + "' at position 6 must be quoted", error.getMessage());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    private static String readFieldText(Wire wire, String key) {
        return wire.read(key).text();
    }

    @Test
    void quotedIndicatorsRemainText() {
        for (char indicator : new char[]{'@', '`'}) {
            Bytes<?> bytes = Bytes.from("name: '" + indicator + "desk'\nqty: 17\n");
            try {
                Wire wire = WireType.YAML_ONLY.apply(bytes);
                assertEquals(indicator + "desk", wire.read("name").text());
                assertEquals(17, wire.read("qty").int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }
}
