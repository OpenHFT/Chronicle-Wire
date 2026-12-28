/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.BytesStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Reads back the JSON that JSONWire writes for each kind of byte-valued DTO field.
 */
class JsonBinaryFieldRoundTripTest extends WireTestCommon {
    private static final byte[] BINARY = {1, 2, 3, -1};

    static class Payloads extends SelfDescribingMarshallable {
        byte[] array;
        Bytes<?> bytes;
        BytesStore<?, ?> store;
        int next;
    }

    static class Containers extends SelfDescribingMarshallable {
        final List<byte[]> list = new ArrayList<>();
        final Map<String, byte[]> map = new LinkedHashMap<>();
        int next;
    }

    @ParameterizedTest(name = "useTypes={0} tagBinary={1}")
    @CsvSource({"true,false", "false,true", "true,true"})
    void taggedFieldsKeepTheirBytes(boolean useTypes, boolean tagBinary) {
        Payloads copy = roundTrip(payloads(), new Payloads(), useTypes, tagBinary);
        assertArrayEquals(BINARY, copy.array);
        assertArrayEquals(BINARY, copy.bytes.toByteArray());
        assertArrayEquals(BINARY, copy.store.toByteArray());
        assertEquals(7, copy.next);
    }

    // On a failure to consume an element the sequence reader does not advance, so bound the test.
    @Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @ParameterizedTest(name = "useTypes={0} tagBinary={1}")
    @CsvSource({"true,false", "false,true", "true,true"})
    void taggedContainerElementsKeepTheirBytes(boolean useTypes, boolean tagBinary) {
        Containers source = new Containers();
        source.list.add(BINARY);
        source.list.add(new byte[0]);
        source.map.put("a", BINARY);
        source.map.put("b", BINARY);
        source.next = 7;

        Containers copy = roundTrip(source, new Containers(), useTypes, tagBinary);
        assertEquals(2, copy.list.size());
        assertArrayEquals(BINARY, copy.list.get(0));
        assertArrayEquals(new byte[0], copy.list.get(1));
        assertEquals(2, copy.map.size());
        assertArrayEquals(BINARY, copy.map.get("a"));
        assertArrayEquals(BINARY, copy.map.get("b"));
        assertEquals(7, copy.next);
    }

    @Test
    void untaggedFieldsReadTheBase64Text() {
        byte[] text = "AQID/w==".getBytes(StandardCharsets.US_ASCII);
        Payloads copy = roundTrip(payloads(), new Payloads(), false, false);
        assertArrayEquals(text, copy.array);
        assertArrayEquals(text, copy.bytes.toByteArray());
        assertArrayEquals(text, copy.store.toByteArray());
        assertEquals(7, copy.next);
    }

    private static Payloads payloads() {
        Payloads source = new Payloads();
        source.array = BINARY;
        source.bytes = Bytes.wrapForRead(BINARY);
        source.store = BytesStore.wrap(BINARY);
        source.next = 7;
        return source;
    }

    private static <T extends SelfDescribingMarshallable> T roundTrip(T source, T copy, boolean useTypes, boolean tagBinary) {
        Bytes<?> json = Bytes.allocateElasticOnHeap();
        try {
            new JSONWire(json).useTypes(useTypes).tagBinary(tagBinary)
                    .getValueOut().marshallable((WriteMarshallable) source);
            new JSONWire(json).useTypes(useTypes)
                    .getValueIn().marshallable((ReadMarshallable) copy);
            return copy;
        } finally {
            json.releaseLast();
        }
    }
}
