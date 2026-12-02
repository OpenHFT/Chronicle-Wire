/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class YamlScalarNumericAliasTest {
    @Test
    void integerAliasLeavesTheCursorAtTheNextKey() {
        Bytes<?> data = Bytes.from("limit: &n 15\ncopy: *n\nnext: 25\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(data);
            assertEquals(15, wire.read("limit").int64());
            assertEquals(15, wire.read("copy").int64());
            assertEquals("next", wire.readEvent(String.class));
            assertEquals(25, wire.getValueIn().int64());
        } finally {
            data.releaseLast();
        }
    }

    @Test
    void decimalAnchorAndTwoAliasesLeaveTheFollowingValueReadable() {
        Bytes<?> data = Bytes.from("price: &p 1.25\ncopy: *p\nagain: *p\nquantity: 5\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(data);
            assertEquals(1.25, wire.read("price").float64());
            assertEquals(1.25, wire.read("copy").float64());
            assertEquals(1.25, wire.read("again").float64());
            assertEquals("quantity", wire.readEvent(String.class));
            assertEquals(5, wire.getValueIn().int64());
        } finally {
            data.releaseLast();
        }
    }

    @Test
    void numericConsumerOverloadsStillRejectCollectionsBeforeCallingBack() {
        for (String content : new String[]{"value: [1, 2]", "value: {x: 1}"}) {
            for (boolean decimal : new boolean[]{false, true}) {
                Bytes<?> data = Bytes.from(content);
                try {
                    ValueIn value = WireType.YAML_ONLY.apply(data).read("value");
                    boolean[] called = {false};
                    if (decimal)
                        assertThrows(UnsupportedOperationException.class, () -> value.float64(called, (c, n) -> c[0] = true));
                    else
                        assertThrows(UnsupportedOperationException.class, () -> value.int64(called, (c, n) -> c[0] = true));
                    assertFalse(called[0]);
                } finally {
                    data.releaseLast();
                }
            }
        }
    }
}
