/*
 * Copyright 2013-2026 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class JsonExplicitBytesTest {
    private static final byte[] BINARY = {1, 2, 3, -1};

    @Test
    void releasedTypedRecordDecodesIntoAReusedArray() {
        Bytes<?> record = Bytes.from("\"payload\": { \"@!binary\" : \"AQID/w==\" }, \"next\":7");
        try {
            JSONWire wire = new JSONWire(record);
            byte[] reuse = new byte[4];
            assertSame(reuse, wire.read("payload").bytes(reuse));
            assertArrayEquals(BINARY, reuse);
            assertEquals(7, wire.read("next").int32());
        } finally {
            record.releaseLast();
        }
    }

    @Test
    void textAndBase64LookingTextRemainLiteral() {
        for (String s : new String[]{"abcd", "hello", "AQID/w=="}) {
            Bytes<?> record = Bytes.from("\"payload\":\"" + s + "\",\"next\":7");
            try {
                JSONWire wire = new JSONWire(record);
                assertArrayEquals(s.getBytes(StandardCharsets.US_ASCII), wire.read("payload").bytes());
                assertEquals(7, wire.read("next").int32());
            } finally {
                record.releaseLast();
            }
        }
    }

    @Test
    void emptyTaggedValueClearsExistingDestination() {
        Bytes<?> record = Bytes.from("\"payload\":{\"@!binary\":\"\"},\"next\":7");
        Bytes<?> output = Bytes.from("old");
        try {
            JSONWire wire = new JSONWire(record);
            wire.read("payload").bytes(output);
            assertEquals(0, output.readRemaining());
            assertEquals(7, wire.read("next").int32());
        } finally {
            output.releaseLast();
            record.releaseLast();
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
    void ordinaryObjectWithAnotherPropertyRemainsText() {
        String object = "{\"@!binary\":\"AQID/w==\",\"mode\":1}";
        Bytes<?> record = Bytes.from("\"payload\":" + object + ",\"next\":7");
        try {
            JSONWire wire = new JSONWire(record);
            assertArrayEquals(object.getBytes(StandardCharsets.US_ASCII), wire.read("payload").bytes());
            assertEquals(7, wire.read("next").int32());
        } finally {
            record.releaseLast();
        }
    }

    @Test
    void badBase64InAnExplicitWrapperGetsAFormatError() {
        Bytes<?> record = Bytes.from("\"payload\":{\"@!binary\":\"not base64\"}");
        try {
            assertThrows(IORuntimeException.class, () -> new JSONWire(record).read("payload").bytes());
        } finally {
            record.releaseLast();
        }
    }
}
