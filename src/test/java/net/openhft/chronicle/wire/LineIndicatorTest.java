/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LineIndicatorTest {
    @Test
    void blockDashReadsEntriesOnTheNextLine() {
        for (String eol : new String[]{"\n", "\r\n"})
            assertEquals("{a=[{x=1}, {x=2}], b=3}",
                    readText(String.join(eol, "a:", "  -", "    x: 1", "  -", "    x: 2", "b: 3", "")));
    }

    @Test
    void inlinePlaceholderLeavesItsSiblingIntact() {
        for (String eol : new String[]{"\n", "\r\n"}) {
            for (String dash : new String[]{"-", "- ", "-\t"})
                assertEquals("{a=-, b=3}", readText("a: " + dash + eol + "b: 3" + eol));
        }
        assertEquals("{a=-1, b=-0.5}", readText("a: -1\nb: -.5\n"));
    }

    private static String readText(String text) {
        Bytes<?> bytes = Bytes.from(text);
        try {
            return String.valueOf(WireType.TEXT.apply(bytes).getValueIn().object());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void directivesAtBothDocumentStartsLeavePercentValuesAsText() {
        String text = "%YAML 1.2\n---\ndesk: %desk\n...\n%YAML 1.2\n---\nquantity: 17\n...\n";
        Bytes<?> bytes = Bytes.from(text);
        try {
            YamlTokeniser tokens = new YamlTokeniser(bytes);
            List<String> values = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                YamlToken token = tokens.next(Integer.MIN_VALUE);
                if (token == YamlToken.STREAM_END)
                    break;
                if (token == YamlToken.DIRECTIVE || token == YamlToken.TEXT)
                    values.add(token + " " + tokens.text());
            }
            assertEquals(YamlToken.STREAM_END, tokens.current());
            assertEquals(Arrays.asList("DIRECTIVE YAML 1.2", "TEXT desk", "TEXT %desk",
                    "DIRECTIVE YAML 1.2", "TEXT quantity", "TEXT 17"), values);
        } finally {
            bytes.releaseLast();
        }
    }
}
