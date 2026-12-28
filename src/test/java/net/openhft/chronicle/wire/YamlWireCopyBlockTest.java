/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Copying from YAML has to see where an indented block ends.
 */
class YamlWireCopyBlockTest extends WireTestCommon {

    private static void assertJson(String expected, String yaml) {
        String json = assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> new WireTypeConverter().yamlToJson(yaml).toString());
        assertEquals(expected, json.replaceAll("\\s+", ""), yaml);
    }

    private static String copyViaBinary(String yaml, Function<WireIn, Object> reader) {
        return assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            Wire binary = WireType.BINARY_LIGHT.apply(Bytes.allocateElasticOnHeap());
            new YamlWire(Bytes.from(yaml)).copyTo(binary);
            try (DocumentContext dc = binary.readingDocument()) {
                return String.valueOf(reader.apply(dc.wire()));
            }
        });
    }

    @Test
    void blockSequence() {
        assertJson("{\"px\":[1,2]}", "px:\n  - 1\n  - 2\n");
        assertJson("{\"px\":[1,2]}", "px:\n  - 1\n  - 2");
    }

    @Test
    void topLevelBlockSequence() {
        assertEquals("[1, 2]", copyViaBinary("- 1\n- 2\n", wire -> wire.getValueIn().object()));
        assertEquals("[1, 2]", copyViaBinary("- 1\n- 2", wire -> wire.getValueIn().object()));
    }

    @Test
    void fieldAfterABlockSequence() {
        assertJson("{\"px\":[1,2],\"b\":3}", "px:\n  - 1\n  - 2\nb: 3\n");
        assertJson("{\"px\":[1,2],\"b\":3}", "px:\n- 1\n- 2\nb: 3\n");
    }

    @Test
    void nestedBlockSequences() {
        assertJson("{\"l\":[{\"a\":[1,2],\"b\":2},{\"c\":3}],\"e\":1}",
                "l:\n  - a:\n      - 1\n      - 2\n    b: 2\n  - c: 3\ne: 1\n");
        assertJson("{\"a\":[[1,2],3],\"b\":5}", "a:\n  -\n    - 1\n    - 2\n  - 3\nb: 5\n");
    }

    @Test
    void fieldAfterABlockMapping() {
        assertJson("{\"a\":{\"b\":1},\"c\":2}", "a:\n  b: 1\nc: 2\n");
        assertJson("{\"a\":{\"b\":{\"c\":1},\"d\":2},\"e\":3}", "a:\n  b:\n    c: 1\n  d: 2\ne: 3\n");
    }

    @Test
    void flowStyleIsUnchanged() {
        assertJson("{\"px\":[1,[2,3],{\"c\":4}],\"b\":3}", "px: [1, [2, 3], {c: 4}]\nb: 3\n");
        assertJson("{\"a\":{\"b\":1},\"c\":2}", "a: {b: 1}\nc: 2\n");
    }

    @Test
    void copyToBinaryWire() {
        String yaml = "a:\n  - x: 1\n    y: 2\n  - x: 3\nb: 4\n";
        assertEquals("[{x=1, y=2}, {x=3}] 4",
                copyViaBinary(yaml, wire -> wire.read("a").object() + " " + wire.read("b").int32()));
    }
}
