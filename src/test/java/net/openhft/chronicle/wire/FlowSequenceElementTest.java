/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FlowSequenceElementTest extends WireTestCommon {
    static class Config extends SelfDescribingMarshallable {
        List<String> items = new ArrayList<>();
        String name;
        int next;
    }

    @Test
    void sequencePolicyHandlesSpacesLinesAndComments() {
        boolean strict = Jvm.getBoolean("wire.rejectEmptySequenceElements");
        for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            for (String gap : new String[]{"", " ", "\n ", " # note, here\n "}) {
                String input = "{ items: [\"x\"," + gap + ", \"y\"], next: 7 }";
                if (strict) {
                    IORuntimeException error = assertThrows(IORuntimeException.class,
                            () -> type.fromString(Config.class, input), type + " " + input);
                    assertTrue(error.toString().contains("Empty flow sequence element"), error::toString);
                } else {
                    Config config = type.fromString(Config.class, input);
                    assertEquals(Arrays.asList("x", "y"), config.items);
                    assertEquals(7, config.next);
                }
            }
        }
    }

    @Test
    void adjacentCommasInUnquotedTextAreScopedToTheSequence() {
        String input = "{ items: [x,,y], next: 7 }";
        if (Jvm.getBoolean("wire.rejectEmptySequenceElements")) {
            assertThrows(IORuntimeException.class, () -> WireType.TEXT.fromString(Config.class, input));
            assertThrows(IORuntimeException.class, () -> WireType.YAML_ONLY.fromString(Config.class, input));
        } else {
            Config config = WireType.TEXT.fromString(Config.class, input);
            assertEquals(Arrays.asList("x,,y"), config.items);
            assertEquals(7, config.next);
        }
    }

    @Test
    void trailingCommaAndQuotedCommasPreserveTheNextField() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            Config config = type.fromString(Config.class, "{ items: [\"x,,y\",], next: 7 }");
            assertEquals(Arrays.asList("x,,y"), config.items);
            assertEquals(7, config.next);
        }
        Config map = WireType.TEXT.fromString(Config.class, "{ name: a,,b, next: 7 }");
        assertEquals("a,,b", map.name);
        assertEquals(7, map.next);
    }
}
