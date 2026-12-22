/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class JsonBinaryWriterPropertyTest extends WireTestCommon {
    @Test
    void propertySelectsTaggedOutputForNewWriters() {
        String key = "wire.json.tagBinary";
        String saved = System.getProperty(key);
        Bytes<?> buffer = Bytes.allocateElasticOnHeap();
        try {
            System.clearProperty(key);
            new JSONWire(buffer).getValueOut().bytes(new byte[]{1, 2, 3});
            assertEquals("\"AQID\"", buffer.toString());
            System.setProperty(key, "true");
            buffer.clear();
            new JSONWire(buffer).getValueOut().bytes(new byte[]{1, 2, 3});
            assertEquals("{\"@!binary\":\"AQID\"}", buffer.toString());
        } finally {
            if (saved == null)
                System.clearProperty(key);
            else
                System.setProperty(key, saved);
            buffer.releaseLast();
        }
    }
}
