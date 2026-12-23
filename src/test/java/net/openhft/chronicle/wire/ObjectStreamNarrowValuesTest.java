/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInput;
import java.io.ObjectOutput;

import static org.junit.jupiter.api.Assertions.*;

class ObjectStreamNarrowValuesTest {
    private static final WireType[] TYPED = {WireType.BINARY, WireType.BINARY_LIGHT, WireType.FIELDLESS_BINARY, WireType.TEXT};
    private static final long NEXT = 0x1122334455667788L;

    @Test
    void typedSignedAndUnsignedTokensRetainTheSameBits() throws IOException {
        for (WireType type : TYPED)
            checkNarrowValues(type);
    }

    @Test
    void rawReadsKeepThePhysicalWidthOfEveryField() throws IOException {
        checkNarrowValues(WireType.RAW);
    }

    @Test
    void namedJsonAndYamlFieldsAcceptUnsignedCharacters() throws IOException {
        for (WireType type : new WireType[]{WireType.JSON_ONLY, WireType.YAML_ONLY}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = type.apply(bytes);
                try (DocumentContext doc = wire.writingDocument()) {
                    doc.wire().write("code").uint16(40000);
                    doc.wire().write("sequence").int64(NEXT);
                }
                try (DocumentContext doc = wire.readingDocument()) {
                    doc.wire().read("code");
                    assertEquals(40000, doc.wire().objectInput().readChar(), type::name);
                    assertEquals(NEXT, doc.wire().read("sequence").int64(), type::name);
                }
            } finally {
                bytes.releaseLast();
            }
        }
    }

    private static void checkNarrowValues(WireType type) throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = type.apply(bytes);
            ObjectOutput out = wire.objectOutput();
            out.write(255);
            out.write(200);
            out.writeByte(-7);
            out.writeChar(40000);
            out.writeShort(-1);
            out.writeChar(65535);
            out.writeLong(NEXT);
            ObjectInput in = wire.objectInput();
            assertEquals(255, in.read(), type::name);
            assertEquals((byte) 200, in.readByte(), type::name);
            assertEquals(249, in.readUnsignedByte(), type::name);
            assertEquals((short) 40000, in.readShort(), type::name);
            assertEquals(65535, in.readUnsignedShort(), type::name);
            assertEquals(65535, in.readChar(), type::name);
            assertEquals(NEXT, in.readLong(), type::name);
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void writersKeepOnlyTheBitsInTheRequestedWidth() throws IOException {
        for (WireType type : new WireType[]{WireType.BINARY, WireType.TEXT, WireType.RAW}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = type.apply(bytes);
                ObjectOutput out = wire.objectOutput();
                out.write(-1);
                out.writeByte(0x1c8);
                out.writeShort(0x18001);
                out.writeChar(-1);
                out.writeLong(NEXT);
                ObjectInput in = wire.objectInput();
                assertEquals(255, in.readUnsignedByte(), type::name);
                assertEquals(-56, in.readByte(), type::name);
                assertEquals(-32767, in.readShort(), type::name);
                assertEquals(65535, in.readChar(), type::name);
                assertEquals(NEXT, in.readLong(), type::name);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void typedValuesOutsideBothRepresentationsAreRejected() {
        for (WireType type : TYPED) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = type.apply(bytes);
                for (int value : new int[]{-129, 256, -32769, 65536})
                    wire.getValueOut().int32(value);
                ObjectInput in = wire.objectInput();
                assertThrows(IllegalStateException.class, in::readByte, type::name);
                assertThrows(IllegalStateException.class, in::readUnsignedByte, type::name);
                assertThrows(IllegalStateException.class, in::readChar, type::name);
                assertThrows(IllegalStateException.class, in::readUnsignedShort, type::name);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void emptyInputKeepsStreamAndDataInputEofContracts() throws IOException {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            ObjectInput in = WireType.RAW.apply(bytes).objectInput();
            assertEquals(-1, in.read());
            assertThrows(EOFException.class, in::readByte);
            assertThrows(EOFException.class, in::readUnsignedByte);
            assertThrows(EOFException.class, in::readShort);
            assertThrows(EOFException.class, in::readUnsignedShort);
            assertThrows(EOFException.class, in::readChar);
        } finally {
            bytes.releaseLast();
        }
    }
}
