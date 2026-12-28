/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FlowAnchorEntryTest {
    @Test
    void firstAndLaterFlowEntriesCanCarryAnAnchor() {
        check("desks: [ &first London, *first, Tokyo ]\nqty: 17\n",
                Arrays.asList("London", "London", "Tokyo"));
        check("desks: [ London, &second Tokyo, *second ]\nqty: 17\n",
                Arrays.asList("London", "Tokyo", "Tokyo"));
    }

    @Test
    void blockSequenceKeepsItsAliasAndNextField() {
        check("desks:\n  - &first London\n  - *first\nqty: 17\n",
                Arrays.asList("London", "London"));
    }

    private static void check(String document, List<String> expected) {
        Bytes<?> bytes = Bytes.from(document);
        try {
            YamlWire wire = new YamlWire(bytes).useTextDocuments();
            List<Object> desks = new ArrayList<>();
            wire.read("desks").sequence(desks, (values, input) -> {
                while (input.hasNextSequenceItem())
                    values.add(input.object());
            });
            assertEquals(expected, desks);
            assertEquals(17, wire.read("qty").int32());
        } finally {
            bytes.releaseLast();
        }
    }
}
