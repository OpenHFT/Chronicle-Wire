/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextJsonEndOfInputPeekTest extends WireTestCommon {
    @Test
    void blankTextHasNoNumberAndDoesNotRewindPastStart() {
        for (String text : new String[]{"", " ", "\t "}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                bytes.append(text);
                Wire wire = WireType.TEXT.apply(bytes);
                assertEquals(0L, wire.getValueIn().int64());
                assertEquals(0, bytes.readRemaining());
                assertTrue(bytes.readPosition() >= bytes.start());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void emptyTextDestinationIsCleared() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            StringBuilder result = new StringBuilder("old");
            WireType.TEXT.apply(bytes).getValueIn().textTo(result);
            assertEquals("", result.toString());
            assertEquals(0, bytes.readPosition());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void endOfTypeStopsAtTheEndOfInput() {
        assertTrue(TextStopCharTesters.END_OF_TYPE.isStopChar(-1));
        assertFalse(TextStopCharTesters.END_OF_TYPE.isStopChar('a'));
    }

    @Test
    void emptyJsonTypePeekPreservesPosition() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            JSONWire wire = (JSONWire) WireType.JSON_ONLY.apply(bytes);
            assertFalse(((JSONWire.JSONValueIn) wire.getValueIn()).hasTypeDefinition());
            assertEquals(0, bytes.readPosition());
            bytes.append("{\"@java.lang.String\":\"hi\"}");
            assertTrue(((JSONWire.JSONValueIn) wire.getValueIn()).hasTypeDefinition());
            assertEquals(0, bytes.readPosition());
            assertEquals("hi", wire.getValueIn().object());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void numericValueAndFollowingTextKeepTheirSeparator() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            bytes.append("qty: 17\nname: sample\n");
            Wire wire = WireType.TEXT.apply(bytes);
            assertEquals(17, wire.read("qty").int32());
            assertEquals("sample", wire.read("name").text());
        } finally {
            bytes.releaseLast();
        }
    }
}
