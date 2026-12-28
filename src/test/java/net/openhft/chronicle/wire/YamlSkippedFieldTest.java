/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class YamlSkippedFieldTest {
    @Test
    void emptyAnchorLeavesTheNextMappingKey() {
        assertFollowingField("&home");
    }

    @Test
    void anchoredAndLiteralFieldsLeaveTheNextMappingKey() {
        for (String value : new String[]{"&home London", "|\n  line one\n  line two", ">\n  undelivered"})
            assertFollowingField(value);
    }

    @Test
    void flowAndBlockSequencesLeaveTheNextMappingKey() {
        for (String value : new String[]{"[ [ London ], [ York ] ]", "[ London, # route\n  York ]",
                "[ &home London, *home ]", "\n  - London\n  - York", "\n  - k: a\n  - k: b"})
            assertFollowingField(value);
    }

    private static void assertFollowingField(String field) {
        Bytes<?> bytes = Bytes.from("extra: " + field + "\nqty: 17\nend: ok\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(bytes);
            wire.read("extra").skipValue();
            assertEquals(17, wire.read("qty").int32(), field);
            assertEquals("ok", wire.read("end").text(), field);
        } finally {
            bytes.releaseLast();
        }
    }
}
