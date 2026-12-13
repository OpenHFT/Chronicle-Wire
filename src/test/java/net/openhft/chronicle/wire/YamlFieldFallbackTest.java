/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import com.sun.management.ThreadMXBean;
import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class YamlFieldFallbackTest {

    static class Quantity extends SelfDescribingMarshallable {
        byte quantity = 23;
        int next = -1;
    }

    static class NestedQuantity extends SelfDescribingMarshallable {
        Quantity inner = new Quantity();
        Byte boxed = 15;
        byte outerByte = 11;
        int after = -1;
    }

    static class NarrowFields extends SelfDescribingMarshallable {
        byte b = 23;
        short s = 45;
        int i = 67;
        int tail = -1;
    }

    @Test
    void yamlFlowOverflowPreservesDefaultAndFollowingField() {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        Quantity ok = WireType.YAML_ONLY.fromString(Quantity.class, "{\"quantity\":100,\"next\":7}");
        assertEquals(100, ok.quantity);
        assertEquals(7, ok.next);

        if (strict) {
            assertThrows(IllegalStateException.class,
                    () -> WireType.YAML_ONLY.fromString(Quantity.class, "{\"quantity\":300,\"next\":7}"));
        } else {
            Quantity overflow = WireType.YAML_ONLY.fromString(Quantity.class, "{\"quantity\":300,\"next\":7}");
            assertEquals(23, overflow.quantity);
            assertEquals(7, overflow.next);
        }
    }

    @Test
    void yamlBlockOverflowPreservesDefaultAndFollowingField() {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        Bytes<?> validBytes = Bytes.from("quantity: 100\nnext: 7\n");
        try {
            Quantity ok = new Quantity();
            ok.readMarshallable(WireType.YAML_ONLY.apply(validBytes));
            assertEquals(100, ok.quantity);
            assertEquals(7, ok.next);
        } finally {
            validBytes.releaseLast();
        }

        Bytes<?> overflowBytes = Bytes.from("quantity: 300\nnext: 7\n");
        try {
            Quantity overflow = new Quantity();
            if (strict) {
                assertThrows(IllegalStateException.class,
                        () -> overflow.readMarshallable(WireType.YAML_ONLY.apply(overflowBytes)));
                assertEquals(23, overflow.quantity);
            } else {
                overflow.readMarshallable(WireType.YAML_ONLY.apply(overflowBytes));
                assertEquals(23, overflow.quantity);
                assertEquals(7, overflow.next);
            }
        } finally {
            overflowBytes.releaseLast();
        }
    }

    @Test
    void yamlMultipleNarrowOverflowsPreserveFollowingField() {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        Bytes<?> bytes = Bytes.from("b: 300\ns: 40000\ni: 3000000000\ntail: 7\n");
        try {
            NarrowFields fields = new NarrowFields();
            if (strict) {
                assertThrows(IllegalStateException.class,
                        () -> fields.readMarshallable(WireType.YAML_ONLY.apply(bytes)));
                assertEquals(23, fields.b);
            } else {
                fields.readMarshallable(WireType.YAML_ONLY.apply(bytes));
                assertEquals(23, fields.b);
                assertEquals(45, fields.s);
                assertEquals(67, fields.i);
                assertEquals(7, fields.tail);
            }
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void yamlNestedDtoFieldFallbackPreservesInnerAndOuterSiblings() {
        boolean strict = Jvm.getBoolean("wire.checkNarrowReadRange");
        if (strict) {
            assertThrows(IllegalStateException.class, () -> WireType.YAML_ONLY.fromString(
                    NestedQuantity.class,
                    "{\"inner\":{\"quantity\":300,\"next\":7},\"boxed\":300,\"outerByte\":300,\"after\":99}"));
        } else {
            NestedQuantity flow = WireType.YAML_ONLY.fromString(
                    NestedQuantity.class,
                    "{\"inner\":{\"quantity\":300,\"next\":7},\"boxed\":300,\"outerByte\":300,\"after\":99}");
            assertEquals(23, flow.inner.quantity);
            assertEquals(7, flow.inner.next);
            assertEquals(11, flow.outerByte);
            assertEquals(99, flow.after);
        }

        Bytes<?> blockBytes = Bytes.from(
                "inner:\n  quantity: 300\n  next: 7\nboxed: 300\nouterByte: 300\nafter: 99\n");
        try {
            NestedQuantity block = new NestedQuantity();
            if (strict) {
                assertThrows(IllegalStateException.class,
                        () -> block.readMarshallable(WireType.YAML_ONLY.apply(blockBytes)));
                assertEquals(23, block.inner.quantity);
            } else {
                block.readMarshallable(WireType.YAML_ONLY.apply(blockBytes));
                assertEquals(23, block.inner.quantity);
                assertEquals(7, block.inner.next);
                assertEquals(11, block.outerByte);
                assertEquals(99, block.after);
            }
        } finally {
            blockBytes.releaseLast();
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void yamlSteadyStateDtoFieldReadsAllocateZeroBytes() {
        java.lang.management.ThreadMXBean rawBean = ManagementFactory.getThreadMXBean();
        Assumptions.assumeTrue(rawBean instanceof ThreadMXBean);
        ThreadMXBean bean = (ThreadMXBean) rawBean;
        Assumptions.assumeTrue(bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled());

        WireMarshaller<NestedQuantity> outerMarshaller = WireMarshaller.of(NestedQuantity.class);
        WireMarshaller.FieldAccess boxedField = findField(outerMarshaller, "boxed");
        WireMarshaller.FieldAccess outerByteField = findField(outerMarshaller, "outerByte");
        WireMarshaller.FieldAccess afterField = findField(outerMarshaller, "after");

        int count = 200;
        StringBuilder payload = new StringBuilder("[");
        for (int i = 0; i < count; i++) {
            if (i > 0)
                payload.append(',');
            payload.append("15,12,99");
        }
        payload.append(']');

        Bytes<?> bytes = Bytes.from(payload.toString());
        try {
            YamlWire wire = new YamlWire(bytes);
            NestedQuantity dto = new NestedQuantity();
            NestedQuantity defaults = new NestedQuantity();
            long tid = Thread.currentThread().getId();

            // Warmup JIT, string interning, and reusable tokeniser state slots (depth 0 and nested depth 1)
            for (int w = 0; w < 20; w++) {
                bytes.readPosition(0);
                wire.getValueIn().resetState();
                wire.getValueIn().sequence(dto, (target, v) -> {
                    for (int i = 0; i < count; i++) {
                        try {
                            boxedField.readValue(target, defaults, v, true);
                            outerByteField.readValue(target, defaults, v, true);
                            afterField.readValue(target, defaults, v, true);
                        } catch (IllegalAccessException e) {
                            throw new AssertionError(e);
                        }
                    }
                });
                assertEquals(Byte.valueOf((byte) 15), dto.boxed);
                assertEquals(12, dto.outerByte);
                assertEquals(99, dto.after);
            }

            bytes.readPosition(0);
            wire.getValueIn().resetState();
            long[] allocated = new long[1];
            wire.getValueIn().sequence(dto, (target, v) -> {
                try {
                    // Prime first triple after resetState()
                    boxedField.readValue(target, defaults, v, true);
                    outerByteField.readValue(target, defaults, v, true);
                    afterField.readValue(target, defaults, v, true);

                    // Some Java 8 MXBeans allocate arrays for each counter read. Measure the probe alone.
                    long probe = Long.MAX_VALUE;
                    for (int sample = 0; sample < 16; sample++) {
                        long startSample = bean.getThreadAllocatedBytes(tid);
                        probe = Math.min(probe, bean.getThreadAllocatedBytes(tid) - startSample);
                    }
                    long before = bean.getThreadAllocatedBytes(tid);
                    for (int i = 1; i < count; i++) {
                        boxedField.readValue(target, defaults, v, true);
                        outerByteField.readValue(target, defaults, v, true);
                        afterField.readValue(target, defaults, v, true);
                    }
                    allocated[0] = bean.getThreadAllocatedBytes(tid) - before - probe;
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
            });
            assertEquals(0L, allocated[0], "Steady-state YamlWire DTO field reads should allocate 0 bytes");
        } finally {
            bytes.releaseLast();
        }
    }

    private static WireMarshaller.FieldAccess findField(WireMarshaller<?> marshaller, String name) {
        for (WireMarshaller.FieldAccess field : marshaller.fields) {
            if (name.equals(field.field.getName()))
                return field;
        }
        throw new AssertionError("Field not found: " + name);
    }
}
