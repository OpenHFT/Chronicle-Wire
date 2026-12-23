/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class YamlSingleMappingListTest {
    static class Desk extends SelfDescribingMarshallable {
        String primary;
    }

    static class Schedule extends SelfDescribingMarshallable {
        List<Desk> desks = new ArrayList<>();
        int qty;
    }

    static class MapSchedule extends SelfDescribingMarshallable {
        List<Map<String, String>> desks;
        int qty;
    }

    static class Names extends SelfDescribingMarshallable {
        List<String> desks = new ArrayList<>(Collections.singletonList("prior"));
        int qty = -1;
    }

    static class Numbers extends SelfDescribingMarshallable {
        List<Integer> desks = new ArrayList<>(Collections.singletonList(9));
        int qty = -1;
    }

    @Test
    void mappingCannotBecomeAnEmptyString() {
        Names names = new Names();
        assertUnsupportedMapping(names);
        assertEquals(Collections.singletonList("prior"), names.desks);
        assertEquals(-1, names.qty);
    }

    @Test
    void mappingCannotBecomeZero() {
        Numbers numbers = new Numbers();
        assertUnsupportedMapping(numbers);
        assertEquals(Collections.singletonList(9), numbers.desks);
        assertEquals(-1, numbers.qty);
    }

    private static void assertUnsupportedMapping(SelfDescribingMarshallable dto) {
        Bytes<?> bytes = Bytes.from("desks: { primary: London }\nqty: 17\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(bytes);
            assertThrows(UnsupportedOperationException.class, () -> dto.readMarshallable(wire));
            wire.getValueIn().skipValue();
            assertEquals(17, wire.read("qty").int32());
            assertEquals(bytes.readLimit(), bytes.readPosition());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void aMappingCreatesOneTypedListElementAndRetainsTheSibling() {
        for (String yaml : new String[]{"desks: { primary: London }\nqty: 17\n",
                "desks:\n  primary: London\nqty: 17\n",
                "desks: [ { primary: London } ]\nqty: 17\n"}) {
            Schedule target = new Schedule();
            List<Desk> previous = target.desks;
            target.desks.add(new Desk());
            target.desks.add(new Desk());
            Bytes<?> bytes = Bytes.from(yaml);
            try {
                target.readMarshallable(WireType.YAML_ONLY.apply(bytes));
                assertSame(previous, target.desks);
                assertEquals(1, target.desks.size());
                assertEquals("London", target.desks.get(0).primary);
                assertEquals(17, target.qty);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void mapElementsMatchAnExplicitSingleElementSequence() {
        MapSchedule literal = WireType.YAML_ONLY.fromString(MapSchedule.class,
                "desks: { primary: London }\nqty: 17\n");
        MapSchedule explicit = WireType.YAML_ONLY.fromString(MapSchedule.class,
                "desks: [ { primary: London } ]\nqty: 17\n");
        assertEquals(Collections.singletonList(Collections.singletonMap("primary", "London")), literal.desks);
        assertEquals(explicit.desks, literal.desks);
        assertEquals(17, literal.qty);
    }

    @Test
    void emptyMappingIsOneElementAndEmptySequenceIsZero() {
        MapSchedule mapped = WireType.YAML_ONLY.fromString(MapSchedule.class, "desks: {}\nqty: 17\n");
        MapSchedule empty = WireType.YAML_ONLY.fromString(MapSchedule.class, "desks: []\nqty: 17\n");
        assertEquals(Collections.singletonList(Collections.emptyMap()), mapped.desks);
        assertTrue(empty.desks.isEmpty());
        assertEquals(17, mapped.qty);
        assertEquals(17, empty.qty);
    }

    @Test
    void twoExplicitListElementsRemainTwoElements() {
        Schedule data = WireType.YAML_ONLY.fromString(Schedule.class,
                "desks: [ { primary: London }, { primary: Tokyo } ]\nqty: 17\n");
        assertEquals(2, data.desks.size());
        assertEquals("Tokyo", data.desks.get(1).primary);
        assertEquals(17, data.qty);
    }
}
