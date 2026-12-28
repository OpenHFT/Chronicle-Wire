/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * An empty byte[] is written as !!binary with no text after it.
 */
class YamlEmptyBinaryTest extends WireTestCommon {

    @Test
    void emptyArrayAndTheFieldsAfterItRoundTrip() {
        Dto dto = new Dto();
        dto.first = new byte[0];
        dto.next = 5;
        dto.object = new byte[0];
        dto.list.add(new byte[0]);
        dto.list.add(new byte[]{1});
        dto.list.add(new byte[0]);
        dto.map.put("empty", new byte[0]);
        dto.map.put("two", new byte[]{2});
        dto.last = new byte[0];

        String text = WireType.YAML_ONLY.asString(dto);
        Dto dto2 = WireType.YAML_ONLY.fromString(Dto.class, text);

        assertArrayEquals(new byte[0], dto2.first, text);
        assertEquals(5, dto2.next, text);
        assertArrayEquals(new byte[0], (byte[]) dto2.object, text);
        assertEquals(3, dto2.list.size(), text);
        assertArrayEquals(new byte[0], dto2.list.get(0), text);
        assertArrayEquals(new byte[]{1}, dto2.list.get(1), text);
        assertArrayEquals(new byte[0], dto2.list.get(2), text);
        assertArrayEquals(new byte[0], dto2.map.get("empty"), text);
        assertArrayEquals(new byte[]{2}, dto2.map.get("two"), text);
        assertArrayEquals(new byte[0], dto2.last, text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ first: !!binary , next: 5 }",
            "{first: !!binary, next: 5}",
            "{ next: 5, first: !!binary }",
            "{\n  first: !!binary ,\n  # comment\n  next: 5\n}",
            "first: !!binary\nnext: 5\n",
            "first: !!binary # comment\nnext: 5\n",
            "first: !!binary \"\"\nnext: 5\n"})
    void emptyArrayIsRead(String yaml) {
        Dto dto = WireType.YAML_ONLY.fromString(Dto.class, yaml);
        assertArrayEquals(new byte[0], dto.first);
        assertEquals(5, dto.next);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ first: !!binary AQI=, next: 5 }",
            "first: !!binary\n  AQI=\nnext: 5\n",
            "{ first: !!binary |\n   AQ\n   I=\n , next: 5 }"})
    void otherArraysAreUnchanged(String yaml) {
        Dto dto = WireType.YAML_ONLY.fromString(Dto.class, yaml);
        assertArrayEquals(new byte[]{1, 2}, dto.first);
        assertEquals(5, dto.next);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ k: 1, b: !!binary , s: s, m: 3, n: 5 }",
            "{ b: !!binary , k: 1, s: s, m: 3, n: 5 }",
            "{ k: 1, s: s, m: 3, n: 5, b: !!binary }",
            "k: 1\ns: s\nb: !!binary\nm: 3\nn: 5\n",
            "{ k: 1, b: &a !!binary , s: s, m: 3, n: 5 }",
            "{ k: 1, b: !!binary \"\", s: s, m: 3, n: 5 }"})
    void emptyArrayIsReadAsText(String yaml) {
        TextDto dto = WireType.YAML_ONLY.fromString(TextDto.class, yaml);
        assertEquals("", dto.b);
        assertOthers(dto);

        BuilderDto dto2 = WireType.YAML_ONLY.fromString(BuilderDto.class, yaml);
        assertEquals("", dto2.b.toString());
        assertOthers(dto2);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ k: 1, b: !!binary QUI=, s: s, m: 3, n: 5 }",
            "k: 1\ns: s\nb: !!binary QUI=\nm: 3\nn: 5\n",
            "{ k: 1, b: hello, s: s, m: 3, n: 5 }"})
    void fieldAfterOtherTextIsKept(String yaml) {
        assertOthers(WireType.YAML_ONLY.fromString(TextDto.class, yaml));
        assertOthers(WireType.YAML_ONLY.fromString(BuilderDto.class, yaml));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ b: !!binary , n: 5 }",
            "b: !!binary\nn: 5\n",
            "{ b: !!binary QUI=, n: 5 }"})
    void nextFieldCanBeReadAfterText(String yaml) {
        String expected = yaml.contains("QUI=") ? "AB" : "";

        Wire wire = WireType.YAML_ONLY.apply(Bytes.from(yaml));
        if (expected.isEmpty())
            assertEquals(expected, wire.read("b").text());
        else
            wire.read("b").text();
        assertEquals(5, wire.read("n").int32());

        Wire wire2 = WireType.YAML_ONLY.apply(Bytes.from(yaml));
        StringBuilder sb = new StringBuilder();
        wire2.read("b").textTo(sb);
        assertEquals(expected, sb.toString());
        assertEquals(5, wire2.read("n").int32());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ k: 1, b: !!binary , s: s, m: 3, n: 5 }",
            "{ k: 1, b: &a !!binary , s: s, m: 3, n: 5 }",
            "k: 1\ns: s\nb: !!binary\nm: 3\nn: 5\n"})
    void fieldOfAnotherTypeKeepsItsDefault(String yaml) {
        expectException("Unable to parse field: b");
        DateDto dto = WireType.YAML_ONLY.fromString(DateDto.class, yaml);
        assertNull(dto.b);
        assertOthers(dto);

        ClassDto dto2 = WireType.YAML_ONLY.fromString(ClassDto.class, yaml);
        assertNull(dto2.b);
        assertOthers(dto2);
    }

    @Test
    void valueWhichCannotBeConvertedDoesNotLoseTheNextField() {
        expectException("Failed to read 'b'");
        assertOthers(WireType.YAML_ONLY.fromString(LongDto.class, "{ k: 1, b: !!binary AQI=, s: s, m: 3, n: 5 }"));
    }

    private static void assertOthers(Others dto) {
        assertEquals("s", dto.s);
        assertEquals(5, dto.n);
        assertEquals(1, dto.k);
        assertEquals(3, dto.m);
    }

    /** The order is not the one in the text. */
    static class Others extends SelfDescribingMarshallable {
        String s;
        int n;
        int k;
        long m;
    }

    static class TextDto extends Others {
        String b;
    }

    static class BuilderDto extends Others {
        StringBuilder b = new StringBuilder();
    }

    static class DateDto extends Others {
        LocalDate b;
    }

    static class ClassDto extends Others {
        Class<?> b;
    }

    static class LongDto extends Others {
        @LongConversion(ShortTextLongConverter.class)
        long b;
    }

    static class Dto extends SelfDescribingMarshallable {
        byte[] first;
        int next;
        Object object;
        List<byte[]> list = new ArrayList<>();
        Map<String, byte[]> map = new LinkedHashMap<>();
        byte[] last;
    }
}
