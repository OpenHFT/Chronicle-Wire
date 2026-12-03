/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ByteArrayDefaultsTest {
    public static class Key extends SelfDescribingMarshallable {
        byte[] code = {1, 2, 3, 4};
        byte[] optional;
    }

    @Test
    void olderRecordAfterNewerRecordRestoresPrivateKeyBytes() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.getValueOut().marshallable(out -> { });
            wire.getValueOut().marshallable(out -> out.write("code").bytes(new byte[]{9, 9, 9, 9}));
            wire.getValueOut().marshallable(out -> { });
            Key first = new Key();
            byte[] original = first.code;
            wire.getValueIn().marshallable(first);
            wire.getValueIn().marshallable(first);
            assertArrayEquals(new byte[]{9, 9, 9, 9}, first.code);
            Key second = new Key();
            wire.getValueIn().marshallable(second);
            assertArrayEquals(new byte[]{1, 2, 3, 4}, second.code);
            assertSame(original, first.code);
            assertNotSame(first.code, second.code);
            assertEquals(bytes.readLimit(), bytes.readPosition());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void resetRestoresNullDifferentLengthAndExplicitlySharedValues() {
        WireMarshaller<Key> marshaller = WireMarshaller.of(Key.class);
        Key target = new Key();
        byte[] template = marshaller.defaultValue().code;
        for (byte[] initial : new byte[][]{null, {}, new byte[7], template}) {
            target.code = initial;
            target.optional = new byte[]{11};
            marshaller.reset(target);
            assertArrayEquals(new byte[]{1, 2, 3, 4}, target.code);
            assertNotSame(template, target.code);
            assertNull(target.optional);
            target.code[0] = 19;
            assertEquals(1, template[0]);
        }
    }

    @Test
    void presentValueDetachesAnExplicitlySharedArrayAndKeepsSiblings() {
        WireMarshaller<Key> marshaller = WireMarshaller.of(Key.class);
        Key target = new Key();
        target.code = marshaller.defaultValue().code;
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.write("code").bytes(new byte[]{5, 6, 7, 8});
            wire.write("optional").bytes(new byte[]{21});
            marshaller.readMarshallableDTOOrder(target, wire, true);
            assertArrayEquals(new byte[]{5, 6, 7, 8}, target.code);
            assertArrayEquals(new byte[]{21}, target.optional);
            assertArrayEquals(new byte[]{1, 2, 3, 4}, marshaller.defaultValue().code);
            assertEquals(bytes.readLimit(), bytes.readPosition());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void overlayLeavesAnAbsentOwnedKeyUntouchedAndExplicitNullClearsIt() {
        WireMarshaller<Key> marshaller = WireMarshaller.of(Key.class);
        Key target = new Key();
        byte[] owned = target.code;
        owned[0] = 77;
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.write("optional").bytes(new byte[0]);
            marshaller.readMarshallableDTOOrder(target, wire, false);
            assertSame(owned, target.code);
            assertEquals(77, target.code[0]);
            assertEquals(0, target.optional.length);
            bytes.clear();
            wire = WireType.BINARY.apply(bytes);
            wire.write("code").nu11();
            marshaller.readMarshallableDTOOrder(target, wire, true);
            assertNull(target.code);
        } finally {
            bytes.releaseLast();
        }
    }
}
