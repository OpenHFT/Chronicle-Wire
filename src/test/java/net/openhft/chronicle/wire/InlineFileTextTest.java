/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InlineFileTextTest {
    public interface Names {
        void name(String value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "=desk", "Zo\u00eb", "\u65e5\u672c", "\uD83D\uDE00"})
    void inlineTextMatchesTheJavaString(String name) throws IOException {
        String yaml = "=name: \"" + name + "\"\n";
        assertEquals(name, field(TextWire.fromFile(yaml)));
        assertEquals(name, field(YamlWire.fromFile(yaml)));

        CSVWire csv = CSVWire.fromFile("=id,name\nrow,\"" + name + "\"\n");
        try {
            assertEquals(name, csv.readEventName(new StringBuilder()).text());
        } finally {
            csv.bytes().releaseLast();
        }

        try (Stream<?> records = WireType.YAML_ONLY.streamFromFile(Map.class, yaml)) {
            List<?> all = records.collect(Collectors.toList());
            assertEquals(1, all.size());
            assertEquals(name, ((Map<?, ?>) all.get(0)).get("name"));
        }

        AtomicReference<String> received = new AtomicReference<>();
        Names names = received::set;
        Wires.replay(yaml, names);
        assertEquals(name, received.get());
    }

    @Test
    void actualTextFileRetainsItsEightBitReader(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("names.txt");
        Files.write(file, "name: Zo\u00eb\n".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals("Zo\u00eb", field(TextWire.fromFile(file.toString())));
    }

    @Test
    void binaryStreamRetainsEveryInlineByte() throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            WireType.BINARY.apply(bytes).getValueOut().text("desk");
            String inline = "=" + new String(bytes.toByteArray(), StandardCharsets.ISO_8859_1);
            try (Stream<String> stream = WireType.BINARY.streamFromFile(String.class, inline)) {
                assertEquals(java.util.Collections.singletonList("desk"), stream.collect(Collectors.toList()));
            }
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void bareEqualsProducesAnEmptyTextStream() throws IOException {
        try (Stream<?> records = WireType.YAML_ONLY.streamFromFile(Map.class, "=")) {
            assertEquals(0L, records.count());
        }
    }

    private static String field(Wire wire) {
        try {
            return wire.read("name").text();
        } finally {
            wire.bytes().releaseLast();
        }
    }
}
