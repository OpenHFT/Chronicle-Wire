/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.nio.BufferUnderflowException;
import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.BytesStore;
import net.openhft.chronicle.bytes.VanillaBytes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextReadWindowResetTest extends WireTestCommon {
    @Test
    void resettingAnUnusedDocumentContextRestoresItsEmptyWindow() {
        BytesStore<?, ?> store = BytesStore.wrap(new byte[32]);
        Bytes<?> bytes = new VanillaBytes<Void>(store) {
            @Override
            public Bytes<Void> readLimit(long limit) {
                if (limit < readPosition())
                    throw new BufferUnderflowException();
                return super.readLimit(limit);
            }
        };
        try {
            bytes.clear();
            TextWire wire = new TextWire(bytes);
            TextReadDocumentContext context = new TextReadDocumentContext(wire);
            bytes.append("event");
            bytes.readPosition(5);
            context.reset();
            assertEquals(0, bytes.readPosition());
            assertEquals(0, bytes.readLimit());
            context.reset();
            bytes.append("next");
            assertEquals("next", bytes.toString());
        } finally {
            bytes.releaseLast();
            store.releaseLast();
        }
    }
}
