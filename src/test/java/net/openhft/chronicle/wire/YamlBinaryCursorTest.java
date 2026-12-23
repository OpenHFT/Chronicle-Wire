/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class YamlBinaryCursorTest {
    @Test
    void consecutiveBinaryValuesAdvanceToTheSecondPayload() {
        Bytes<?> input = Bytes.from("!!binary CxYhLA==\n!!binary N0I=\n");
        Bytes<?> payload = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.YAML_ONLY.apply(input);
            wire.getValueIn().bytes(payload);
            assertArrayEquals(new byte[]{11, 22, 33, 44}, payload.toByteArray());
            wire.getValueIn().bytes(payload);
            assertArrayEquals(new byte[]{55, 66}, payload.toByteArray());
        } finally {
            payload.releaseLast();
            input.releaseLast();
        }
    }

    @Test
    void namedSequenceFieldSurvivesABinaryCallback() {
        Bytes<?> input = Bytes.from("payload: !!binary CxYhLA==\nsequence: 73\n");
        try {
            Wire wire = WireType.YAML_ONLY.apply(input);
            StringBuilder name = new StringBuilder();
            wire.read(name).bytes(bytes -> {
                assertEquals(4, bytes.readRemaining());
                assertEquals(11, bytes.readUnsignedByte());
            });
            assertEquals("payload", name.toString());
            assertEquals(73, wire.read(name).int32());
            assertEquals("sequence", name.toString());
        } finally {
            input.releaseLast();
        }
    }
}
