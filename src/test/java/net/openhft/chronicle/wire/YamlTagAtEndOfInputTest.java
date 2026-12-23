/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * A tag indicator can be the last character of truncated YAML.
 */
public class YamlTagAtEndOfInputTest extends WireTestCommon {
    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static String read(String input, String field) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            Bytes<?> bytes = Bytes.from(input);
            try {
                return new YamlWire(bytes).read(field).text();
            } finally {
                bytes.releaseLast();
            }
        }, input);
    }

    @Test
    public void missingFieldIsAbsent() {
        for (String input : new String[]{"k: !", "k: 1\nz: !", "k: ! ", "k: !\n", "k: !t", "k: {a: !", "!"})
            assertNull(input, read(input, "m"));
    }

    @Test
    public void unclosedSequenceIsNotReadForEver() {
        String value;
        try {
            value = read("k: [!", "m");
        } catch (IllegalStateException e) {
            value = null; // the sequence may be reported as unclosed
        }
        assertNull(value);
    }

    @Test
    public void earlierFieldIsStillRead() {
        assertEquals("1", read("k: 1\nz: !", "k"));
        assertEquals("2", read("z: ! 1\nk: 2", "k"));
    }

    @Test
    public void tokeniserStopsAtTheEndOfTheInput() {
        String tokens = assertTimeoutPreemptively(LIMIT, () -> {
            Bytes<?> bytes = Bytes.from("k: !");
            try {
                YamlTokeniser tokeniser = new YamlTokeniser(bytes);
                StringBuilder sb = new StringBuilder();
                while (tokeniser.next() != YamlToken.STREAM_END && tokeniser.current() != YamlToken.NONE)
                    sb.append(tokeniser.current()).append('[').append(tokeniser.text()).append("] ");
                return sb.toString();
            } finally {
                bytes.releaseLast();
            }
        });
        assertEquals("DIRECTIVES_END[] MAPPING_START[] MAPPING_KEY[] TEXT[k] TAG[] ", tokens);
    }
}
