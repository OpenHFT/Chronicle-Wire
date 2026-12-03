/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SharedDefaultsTest {
    enum Flag { ON }

    public static class Fields {
        StringBuilder text = new StringBuilder("sample");
        List<Integer> numbers = new ArrayList<>(Arrays.asList(1, 2));
        List<String> names = new ArrayList<>(Collections.singletonList("name"));
        Map<String, Integer> counts = new LinkedHashMap<>(Collections.singletonMap("one", 1));
        EnumSet<Flag> flags = EnumSet.of(Flag.ON);

        String snapshot() {
            return Arrays.asList(text, numbers, names, counts, flags).toString();
        }
    }

    private static Fields sharing(Fields defaults) {
        Fields target = new Fields();
        target.text = defaults.text;
        target.numbers = defaults.numbers;
        target.names = defaults.names;
        target.counts = defaults.counts;
        target.flags = defaults.flags;
        return target;
    }

    @Test
    void resetRestoresIndependentFields() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        Fields target = new Fields();
        target.text.setLength(0);
        target.numbers.clear();
        target.names.clear();
        target.counts.clear();
        target.flags.clear();
        marshaller.reset(target);
        assertEquals(new Fields().snapshot(), target.snapshot());
    }

    @Test
    void resetPreservesSharedFields() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        Fields target = sharing(marshaller.defaultValue());
        marshaller.reset(target);
        assertEquals(new Fields().snapshot(), target.snapshot());
        assertEquals(new Fields().snapshot(), marshaller.defaultValue().snapshot());
    }

    @Test
    void resetPreservesDefaultInstance() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        marshaller.reset(marshaller.defaultValue());
        assertEquals(new Fields().snapshot(), marshaller.defaultValue().snapshot());
    }

    @Test
    void missingFieldsPreserveSharedDefaultsInDtoOrder() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        Fields target = sharing(marshaller.defaultValue());
        TextWire wire = TextWire.from("");
        try {
            marshaller.readMarshallableDTOOrder(target, wire, true);
            assertEquals(new Fields().snapshot(), target.snapshot());
            assertEquals(new Fields().snapshot(), marshaller.defaultValue().snapshot());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void explicitValuesLeaveDefaultContainersIntact() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        Fields target = sharing(marshaller.defaultValue());
        TextWire wire = TextWire.from("numbers: [3], names: [changed], counts: {two: 2}, flags: []");
        try {
            marshaller.readMarshallableDTOOrder(target, wire, false);
            assertEquals("[sample, [3], [changed], {two=2}, []]", target.snapshot());
            assertEquals(new Fields().snapshot(), marshaller.defaultValue().snapshot());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void nullCollectionsRestoreTheSharedDefaults() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        Fields target = sharing(marshaller.defaultValue());
        TextWire wire = TextWire.from("numbers: !!null \"\", names: !!null \"\", counts: !!null \"\", flags: !!null \"\"");
        try {
            marshaller.readMarshallableDTOOrder(target, wire, false);
            assertEquals(new Fields().snapshot(), target.snapshot());
            assertEquals(new Fields().snapshot(), marshaller.defaultValue().snapshot());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void explicitTextLeavesTheSharedBuilderIntact() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        Fields reader = sharing(marshaller.defaultValue());
        TextWire wire = TextWire.from("text: updated");
        try {
            marshaller.readMarshallableDTOOrder(reader, wire, false);
            assertEquals("updated", reader.text.toString());
            assertEquals("sample", marshaller.defaultValue().text.toString());
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void resetDetachesTheSharedBuilderAndPreservesAnOwnedBuilder() {
        WireMarshaller<Fields> marshaller = WireMarshaller.of(Fields.class);
        Fields reader = sharing(marshaller.defaultValue());
        marshaller.reset(reader);
        StringBuilder owned = reader.text;
        owned.append(" changed");
        assertEquals("sample", marshaller.defaultValue().text.toString());
        marshaller.reset(reader);
        assertSame(owned, reader.text);
        assertEquals("sample", reader.text.toString());
    }
}
