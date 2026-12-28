/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class NumberedFieldIdentityTest {
    @Test
    void outOfOrderLookupReturnsEachFieldsOwnValue() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire w = new BinaryWire(b, false, true, false, Integer.MAX_VALUE, "binary");
            w.write("bid").int32(11);
            w.write("ask").int32(22);
            assertEquals(22, w.read("ask").int32());
            assertEquals(11, w.read("bid").int32());
        } finally {
            b.releaseLast();
        }
    }

    @Test
    void absentFieldDoesNotTakeTheNextFieldsValue() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire w = new BinaryWire(b, false, true, false, Integer.MAX_VALUE, "binary");
            w.write("bid").int32(11);
            w.write("ask").int32(22);
            assertEquals(11, w.read("bid").int32());
            assertFalse(w.read("size").isPresent());
            assertEquals(22, w.read("ask").int32());
        } finally {
            b.releaseLast();
        }
    }

    @Test
    void numericStringUsesTheWritersFieldCode() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire w = new BinaryWire(b, false, true, false, Integer.MAX_VALUE, "binary");
            w.write("7").int32(11);
            w.write("2").int32(22);
            assertEquals(22, w.read("2").int32());
            assertEquals(11, w.read("7").int32());
        } finally {
            b.releaseLast();
        }
    }

    @Test
    void explicitCodesTakePrecedenceOverNumericLookingNames() {
        WireKey key = new WireKey() {
            public CharSequence name() { return "2"; }
            public int code() { return 7; }
        };
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire w = new BinaryWire(b, false, true, false, Integer.MAX_VALUE, "binary");
            w.write("2").int32(22);
            w.write(key).int32(77);
            assertEquals(77, w.read(key).int32());
            assertEquals(22, w.read("2").int32());
        } finally {
            b.releaseLast();
        }
    }

    @Test
    void honoursFieldAliasesResolvedByASubclass() {
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire w = new BinaryWire(b, false, true, false, Integer.MAX_VALUE, "binary") {
                @Override
                protected StringBuilder readFieldNumber(CharSequence keyName, int keyCode, StringBuilder name, long id) {
                    if ("price".contentEquals(keyName) && id == 7)
                        return name.append(keyName);
                    return super.readFieldNumber(keyName, keyCode, name, id);
                }
            };
            w.write("7").int32(101);
            assertEquals(101, w.read("price").int32());
        } finally {
            b.releaseLast();
        }
    }

    @Test
    void explicitMinimumIdIsDistinctFromAnUnnamedRead() {
        WireKey key = new WireKey() {
            public CharSequence name() { return "minimum"; }
            public int code() { return Integer.MIN_VALUE; }
        };
        Bytes<?> b = Bytes.allocateElasticOnHeap();
        try {
            BinaryWire w = new BinaryWire(b, false, true, false, Integer.MAX_VALUE, "binary");
            w.write("other").int32(12);
            w.write(key).int32(34);
            assertEquals(34, w.read(key).int32());
            assertEquals(12, w.read("other").int32());
        } finally {
            b.releaseLast();
        }
    }
}
