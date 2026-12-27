/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class YamlFlowPolicyTest {
    static class Config extends SelfDescribingMarshallable {
        String host;
        int port;
    }

    @Test
    void completeCollectionsReadInEitherMode() {
        assertEquals(Arrays.asList("alpha", "beta"), parse("[alpha, beta]"));
        Config config = WireType.YAML_ONLY.fromString(Config.class, "{ host: db01, port: 5 }");
        assertEquals("db01", config.host);
        assertEquals(5, config.port);
    }

    @Test
    void missingBraceUsesTheStartupPolicy() {
        String text = "{ host: db01, port: 5";
        if (Jvm.getBoolean("wire.yaml.strictFlow")) {
            IORuntimeException e = assertThrows(IORuntimeException.class,
                    () -> WireType.YAML_ONLY.fromString(Config.class, text));
            assertEquals("Unterminated '{' at end of input", e.getMessage());
        } else {
            Config config = WireType.YAML_ONLY.fromString(Config.class, text);
            assertEquals("db01", config.host);
            assertEquals(5, config.port);
        }
    }

    @Test
    void missingBracketUsesTheStartupPolicy() {
        if (Jvm.getBoolean("wire.yaml.strictFlow")) {
            IORuntimeException e = assertThrows(IORuntimeException.class, () -> parse("[alpha, beta"));
            assertEquals("Unterminated '[' at end of input", e.getMessage());
        } else {
            assertEquals(Arrays.asList("alpha", "beta"), parse("[alpha, beta"));
        }
    }

    @Test
    void wrongCloserReportsTheSelectedFailure() {
        if (Jvm.getBoolean("wire.yaml.strictFlow")) {
            IORuntimeException e = assertThrows(IORuntimeException.class, () -> parse("[1, 2}"));
            assertEquals("Expected ']' but was '}'", e.getMessage());
        } else {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> parse("[1, 2}"));
            assertEquals("Unexpected '}'", e.getMessage());
        }
    }

    private static Object parse(String text) {
        Bytes<?> bytes = Bytes.from(text);
        try {
            return WireType.YAML_ONLY.apply(bytes).getValueIn().object();
        } finally {
            bytes.releaseLast();
        }
    }
}
