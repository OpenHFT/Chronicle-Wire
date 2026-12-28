/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class YamlBlockIndicatorTest {
    public static class Config extends SelfDescribingMarshallable {
        String name;
        int revision;
    }

    private static void assertBlock(String literal, String expected) {
        String source = "name: " + literal + "\nrevision: 42\n";
        Bytes<?> bytes = Bytes.from(source);
        try {
            Wire wire = WireType.YAML_ONLY.apply(bytes);
            assertEquals(expected, wire.read("name").text());
            assertEquals(42, wire.read("revision").int32());
        } finally {
            bytes.releaseLast();
        }
        Config config = WireType.YAML_ONLY.fromString(Config.class, source);
        assertEquals(expected, config.name);
        assertEquals(42, config.revision);
    }

    @Test
    void bracketsAndBracesInsideABlockValueAreData() {
        for (String value : Arrays.asList("arr[0]", "a]b", "f{x}", "a}b"))
            assertBlock(value, value);
    }

    @Test
    void readsPastEmptyBracketsInABlockValue() {
        assertBlock("book[]#active", "book[]#active");
        assertBlock("price[][]/closing", "price[][]/closing");
    }

    @Test
    void arrayTypeStillEndsAtTheNextField() {
        Bytes<?> bytes = Bytes.from("type: !type byte[]\nrevision: 42\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(bytes);
            assertEquals(byte[].class, wire.read("type").typeLiteral());
            assertEquals(42, wire.read("revision").int32());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void embeddedHashSurvivesInABlockValue() {
        assertBlock("http://example.test/p#section", "http://example.test/p#section");
    }

    @Test
    void commentsAndQuotedValuesKeepTheirBoundaries() {
        assertBlock("value # a comment with } and [", "value");
        assertBlock("\"a [b] # {c}\"", "a [b] # {c}");
        assertBlock("int[]", "int[]");
    }

    @Test
    void nestedFlowCollectionStillEndsBeforeTheNextField() {
        Bytes<?> bytes = Bytes.from("items: [a, b, c]\nrevision: 42\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(bytes);
            assertEquals(Arrays.asList("a", "b", "c"), wire.read("items").object(List.class));
            assertEquals(42, wire.read("revision").int32());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void preservesExistingCommaSeparatedFields() {
        Config value = WireType.YAML_ONLY.fromString(Config.class, "name: x, revision: 42,\n");
        assertEquals("x", value.name);
        assertEquals(42, value.revision);
    }
}
