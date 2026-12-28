/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.ObjectInput;

import static org.junit.jupiter.api.Assertions.*;

class ObjectInputReuseTest {
    private static final WireType[] TYPES = {WireType.RAW, WireType.BINARY, WireType.FIELDLESS_BINARY, WireType.TEXT, WireType.YAML_ONLY};

    @Test
    void clearingTheWireDiscardsItsUnreadArraySuffix() throws IOException {
        for (WireType type : TYPES) checkReuse(type, false);
    }

    @Test
    void resettingTheWireDiscardsItsUnreadArraySuffix() throws IOException {
        for (WireType type : TYPES) checkReuse(type, true);
    }

    private static void checkReuse(WireType type, boolean reset) throws IOException {
        Bytes<?> raw = Bytes.allocateElasticOnHeap();
        Bytes<?> decoded = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(raw);
            ObjectInput held = wire.objectInput();
            wire.objectOutput().write(new byte[]{11,22,33,44});
            wire.objectOutput().write(new byte[]{7,8});
            byte[] pair = new byte[2];
            assertEquals(2, held.read(pair));
            assertArrayEquals(new byte[]{11,22}, pair, type::name);
            if (reset) wire.reset(); else wire.clear();

            wire.objectOutput().write(new byte[]{55,66,77,88});
            wire.objectOutput().write(new byte[]{91,92});
            wire.getValueIn().bytes(decoded);
            assertArrayEquals(new byte[]{55,66,77,88}, decoded.toByteArray(), type::name);
            assertEquals(2, held.read(pair), type::name);
            assertArrayEquals(new byte[]{91,92}, pair, type::name);
        } finally {
            decoded.releaseLast();
            raw.releaseLast();
        }
    }
}
