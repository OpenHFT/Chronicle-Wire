/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.BytesStore;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class JsonExplicitBytesTest {
    private static final byte[] BINARY = {1, 2, 3, -1};

    @Test
    void releasedTypedRecordDecodesIntoAReusedArray() {
        Bytes<?> entry = Bytes.from("\"payload\": { \"@!binary\" : \"AQID/w==\" }, \"next\":7");
        try {
            JSONWire wire = new JSONWire(entry);
            byte[] reuse = new byte[4];
            assertSame(reuse, wire.read("payload").bytes(reuse));
            assertArrayEquals(BINARY, reuse);
            assertEquals(7, wire.read("next").int32());
        } finally {
            entry.releaseLast();
        }
    }

    @Test
    void textAndBase64LookingTextRemainLiteral() {
        for (String s : new String[]{"abcd", "hello", "AQID/w=="}) {
            Bytes<?> entry = Bytes.from("\"payload\":\"" + s + "\",\"next\":7");
            try {
                JSONWire wire = new JSONWire(entry);
                assertArrayEquals(s.getBytes(StandardCharsets.US_ASCII), wire.read("payload").bytes());
                assertEquals(7, wire.read("next").int32());
            } finally {
                entry.releaseLast();
            }
        }
    }

    @Test
    void emptyTaggedValueClearsExistingDestination() {
        Bytes<?> entry = Bytes.from("\"payload\":{\"@!binary\":\"\"},\"next\":7");
        Bytes<?> output = Bytes.from("old");
        try {
            JSONWire wire = new JSONWire(entry);
            wire.read("payload").bytes(output);
            assertEquals(0, output.readRemaining());
            assertEquals(7, wire.read("next").int32());
        } finally {
            output.releaseLast();
            entry.releaseLast();
        }
    }

    static class Message extends SelfDescribingMarshallable {
        Bytes<?> payload;
        int next;
    }

    @Test
    void dtoBytesFieldConsumesOnlyTheTaggedValue() {
        Message message = WireType.JSON.fromString(Message.class, "{\"payload\":{\"@!binary\":\"AQID/w==\"},\"next\":7}");
        try {
            assertArrayEquals(BINARY, message.payload.toByteArray());
            assertEquals(7, message.next);
        } finally {
            message.payload.releaseLast();
        }
    }

    @Test
    void typedStoreAndArrayAccessorsRecogniseTheExplicitTag() {
        for (boolean types : new boolean[]{false, true}) {
            for (Class<?> type : new Class<?>[]{Bytes.class, BytesStore.class, byte[].class}) {
                Bytes<?> entry = Bytes.from("\"payload\":{\"@!binary\":\"AQID/w==\"},\"next\":7");
                try {
                    JSONWire wire = new JSONWire(entry).useTypes(types);
                    Object payload = wire.read("payload").object(type);
                    if (type == byte[].class) {
                        assertArrayEquals(BINARY, (byte[]) payload);
                    } else {
                        BytesStore<?, ?> store = (BytesStore<?, ?>) payload;
                        try {
                            assertArrayEquals(BINARY, store.toByteArray());
                        } finally {
                            store.releaseLast();
                        }
                    }
                    assertEquals(7, wire.read("next").int32());
                } finally {
                    entry.releaseLast();
                }
            }
        }
    }

    @Test
    void genericTypedReadReturnsTheBinaryStoreAndPreservesTheNextField() {
        Bytes<?> entry = Bytes.from("\"payload\":{\"@!binary\":\"AQID/w==\"},\"next\":7");
        try {
            JSONWire wire = new JSONWire(entry).useTypes(true);
            BytesStore<?, ?> store = (BytesStore<?, ?>) wire.read("payload").object();
            try {
                assertArrayEquals(BINARY, store.toByteArray());
            } finally {
                store.releaseLast();
            }
            assertEquals(7, wire.read("next").int32());
        } finally {
            entry.releaseLast();
        }
    }

    @Test
    void ordinaryObjectWithAnotherPropertyRemainsText() {
        String object = "{\"@!binary\":\"AQID/w==\",\"mode\":1}";
        Bytes<?> entry = Bytes.from("\"payload\":" + object + ",\"next\":7");
        try {
            JSONWire wire = new JSONWire(entry);
            assertArrayEquals(object.getBytes(StandardCharsets.US_ASCII), wire.read("payload").bytes());
            assertEquals(7, wire.read("next").int32());
        } finally {
            entry.releaseLast();
        }
    }

    @Test
    void badBase64InAnExplicitWrapperGetsAFormatError() {
        Bytes<?> entry = Bytes.from("\"payload\":{\"@!binary\":\"not base64\"}");
        try {
            ValueIn valueIn = new JSONWire(entry).read("payload");
            assertThrows(IORuntimeException.class, () -> valueIn.bytes());
        } finally {
            entry.releaseLast();
        }
    }
}
