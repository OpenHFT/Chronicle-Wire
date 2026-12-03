/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.pool.ClassLookup;
import net.openhft.chronicle.core.util.ClassNotFoundRuntimeException;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Type;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JSONDeclaredTypeTest {
    static class Fields extends SelfDescribingMarshallable {
        Class<?> owner;
        Type kind;
        Object attributes;
        int quantity;
    }

    @Test
    void fieldsRoundTripWithoutInterpretingApplicationMap() {
        Fields sent = new Fields();
        sent.owner = StringBuilder.class;
        sent.kind = Long.class;
        sent.attributes = Collections.singletonMap("@type", "String");
        sent.quantity = 37;
        Fields back = WireType.JSON.fromString(Fields.class, WireType.JSON.asString(sent));
        assertEquals(sent.owner, back.owner);
        assertEquals(sent.kind, back.kind);
        assertEquals(sent.attributes, back.attributes);
        assertEquals(37, back.quantity);
    }

    @Test
    void usesTheReaderAliasAndConsumesOnlyOneValue() {
        Bytes<?> bytes = Bytes.from(" { \"@type\" : \"DeskAlias\" } , 57");
        try {
            Wire wire = WireType.JSON.apply(bytes);
            ClassLookup aliases = wire.classLookup().wrap();
            aliases.addAlias(StringBuffer.class, "DeskAlias");
            wire.classLookup(aliases);
            assertEquals(StringBuffer.class, wire.getValueIn().object(null, Class.class, false));
            assertEquals(57, wire.getValueIn().int32());
            bytes.readPosition(0);
            Type using = Integer.class;
            assertEquals(StringBuffer.class, wire.getValueIn().object(using, Type.class));
            assertEquals(57, wire.getValueIn().int32());
            bytes.readPosition(0);
            assertEquals(StringBuffer.class, wire.getValueIn().object(unused -> fail("unexpected factory call"), Type.class));
            assertEquals(57, wire.getValueIn().int32());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void unknownDescriptorCanBeReadAsType() {
        Bytes<?> bytes = Bytes.from("{\"@type\":\"UnknownDeskDescriptor\"},23");
        try {
            ValueIn in = WireType.JSON.apply(bytes).getValueIn();
            assertEquals("UnknownDeskDescriptor", in.object(null, Type.class).getTypeName());
            assertEquals(23, in.int32());
            bytes.readPosition(0);
            assertThrows(ClassNotFoundRuntimeException.class, () -> in.object(Class.class));
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void ordinaryReadsKeepKnownAndUnknownNamesAsMapEntries() {
        for (String name : new String[]{"String", "UnknownDeskDescriptor"}) {
            Bytes<?> bytes = Bytes.from("{\"@type\":\"" + name + "\"},31");
            try {
                ValueIn in = WireType.JSON.apply(bytes).getValueIn();
                Map<String, String> expected = Collections.singletonMap("@type", name);
                assertEquals(expected, in.object());
                assertEquals(31, in.int32());
                bytes.readPosition(0);
                assertEquals(expected, in.object(Object.class));
                assertEquals(31, in.int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void onlyQuotedNamesInSingleKeyObjectsAreTypeDescriptors() {
        for (String input : new String[]{"{\"@type\":17}", "{\"@type\":null}",
                "{\"@type\":[1]}", "{\"@type\":\"String\",\"qty\":17}", "{\"desk\":\"London\"}"}) {
            Bytes<?> bytes = Bytes.from(input + ",23");
            try {
                ValueIn in = WireType.JSON.apply(bytes).getValueIn();
                assertThrows(ClassNotFoundRuntimeException.class, () -> in.object(Type.class), input);
                assertEquals(0L, bytes.readPosition(), input);
            } finally {
                bytes.releaseLast();
            }
        }
    }
}
