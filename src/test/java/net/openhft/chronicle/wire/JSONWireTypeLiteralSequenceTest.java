/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static net.openhft.chronicle.wire.WireType.JSON_ONLY;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Type literals written as {"@type":"X"} must only consume a following ',' and leave a closing ']' or '}'
 * for the enclosing sequence or marshallable.
 */
public class JSONWireTypeLiteralSequenceTest {

    @Test
    public void listOfClassesRoundTrips() {
        TypesList dto = new TypesList();
        dto.types.add(String.class);
        dto.types.add(Long.class);
        dto.b = 57;
        String json = JSON_ONLY.asString(dto);
        TypesList back = JSON_ONLY.fromString(TypesList.class, json);
        assertEquals(Arrays.<Class<?>>asList(String.class, Long.class), back.types);
        assertEquals(1, back.a);
        assertEquals(57, back.b);
    }

    @Test
    public void listOfOneClassRoundTrips() {
        TypesList dto = new TypesList();
        dto.types.add(String.class);
        dto.b = 57;
        String json = JSON_ONLY.asString(dto);
        TypesList back = JSON_ONLY.fromString(TypesList.class, json);
        assertEquals(Arrays.<Class<?>>asList(String.class), back.types);
        assertEquals(57, back.b);
    }

    @Test
    public void arrayOfClassesRoundTrips() {
        TypesArray dto = new TypesArray();
        dto.types = new Class<?>[]{String.class, Long.class};
        dto.b = 57;
        String json = JSON_ONLY.asString(dto);
        TypesArray back = JSON_ONLY.fromString(TypesArray.class, json);
        assertArrayEquals(new Class<?>[]{String.class, Long.class}, back.types);
        assertEquals(57, back.b);
    }

    @Test
    public void singleClassFieldStillRoundTrips() {
        OneType dto = new OneType();
        dto.type = String.class;
        dto.b = 57;
        String json = JSON_ONLY.asString(dto);
        OneType back = JSON_ONLY.fromString(OneType.class, json);
        assertEquals(String.class, back.type);
        assertEquals(57, back.b);
    }

    @Test
    public void typeLiteralLeavesClosingBracketForSequence() {
        Bytes<?> bytes = Bytes.from("[{\"@type\":\"String\"},{\"@type\":\"long\"}],\"b\":2");
        try {
            Wire wire = JSON_ONLY.apply(bytes);
            List<Object> out = new ArrayList<>();
            wire.getValueIn().sequence(out, (l, v) -> {
                int n = 0;
                while (v.hasNextSequenceItem() && n++ < 5)
                    l.add(v.typeLiteral());
            });
            assertEquals(Arrays.<Object>asList(String.class, Long.class), out);
            assertEquals("\"b\":2", wire.bytes().toString());
        } finally {
            bytes.releaseLast();
        }
    }

    static class TypesList extends SelfDescribingMarshallable {
        int a = 1;
        List<Class<?>> types = new ArrayList<>();
        int b = 2;
    }

    static class TypesArray extends SelfDescribingMarshallable {
        int a = 1;
        Class<?>[] types;
        int b = 2;
    }

    static class OneType extends SelfDescribingMarshallable {
        Class<?> type;
        int b = 2;
    }
}
