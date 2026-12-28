/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.BytesStore;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JsonNamedBytesWriterTest {
    private String write(Object value, String type, boolean typed) {
        Bytes<?> destination = Bytes.allocateElasticOnHeap();
        try {
            JSONWire wire = new JSONWire(destination).useTypes(typed);
            wire.getValueOut().marshallable(w -> {
                if (value instanceof byte[])
                    w.write("payload").bytes(type, (byte[]) value);
                else
                    w.write("payload").bytes(type, (BytesStore<?, ?>) value);
                w.write("next").int32(7);
            });
            return destination.toString();
        } finally {
            destination.releaseLast();
        }
    }

    @Test
    void namedStoreWritesTheSameQuotedValueAsTheArray() {
        byte[] payload = {1, 2, 3, -1};
        Bytes<?> source = Bytes.wrapForRead(new byte[]{99, 1, 2, 3, -1, 98});
        try {
            source.readPositionRemaining(1, payload.length);
            for (String type : new String[]{"!binary", "gzip"}) {
                for (boolean typed : new boolean[]{false, true}) {
                    String expected = "{\"payload\":" + (typed ? "{\"@" + type + "\":\"AQID/w==\"}" : "\"AQID/w==\"") + ",\"next\":7}";
                    assertEquals(expected, write(payload, type, typed));
                    assertEquals(expected, write(source, type, typed));
                    assertEquals(1, source.readPosition());
                    assertEquals(payload.length, source.readRemaining());
                }
            }
        } finally {
            source.releaseLast();
        }
    }

    @Test
    void nullAndEmptyNamedStoresProduceDifferentJsonValues() {
        Bytes<?> empty = Bytes.wrapForRead(new byte[0]);
        try {
            for (boolean typed : new boolean[]{false, true}) {
                assertEquals("{\"payload\":null,\"next\":7}", write(null, "!binary", typed));
                assertEquals(write(new byte[0], "!binary", typed), write(empty, "!binary", typed));
            }
        } finally {
            empty.releaseLast();
        }
    }
}
