/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * {@link WireType#READ_ANY} reads through the wire it detects, so the limit must reach that wire.
 */
public class ReadAnyWireMaxDepthTest extends WireTestCommon {
    private static final WireType[] FORMATS = {WireType.TEXT, WireType.BINARY_LIGHT, WireType.BINARY};

    /** Reads as many levels as the input has, however the caller set the limit. */
    private static int depth(Object map) {
        return WireContainerDepthLimitTest.measureMapDepth(map);
    }

    @Test
    public void limitSetBeforeDetection() {
        for (WireType format : FORMATS) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                WireContainerDepthLimitTest.writeNestedMaps(format.apply(bytes), 6);
                long end = bytes.writePosition();
                Wire shallow = WireType.READ_ANY.apply(bytes);
                shallow.maxDepth(5);
                assertEquals(5, shallow.maxDepth());
                assertThrows(format.toString(), IORuntimeException.class, () -> shallow.getValueIn().object());

                bytes.readPositionRemaining(0, end);
                Wire deepEnough = WireType.READ_ANY.apply(bytes);
                deepEnough.maxDepth(6);
                assertEquals(format.toString(), 6, depth(deepEnough.getValueIn().object()));
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void limitCanBeRaisedAboveTheDefault() {
        int levels = AbstractWire.DEFAULT_MAX_DEPTH + 72;
        for (WireType format : FORMATS) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire writer = format.apply(bytes);
                WireContainerDepthLimitTest.writeNestedMaps(writer, levels);
                long end = bytes.writePosition();
                Wire byDefault = WireType.READ_ANY.apply(bytes);
                assertThrows(format.toString(), IORuntimeException.class, () -> byDefault.getValueIn().object());

                bytes.readPositionRemaining(0, end);
                Wire raised = WireType.READ_ANY.apply(bytes);
                raised.maxDepth(500);
                assertEquals(format.toString(), levels, depth(raised.getValueIn().object()));
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void limitChangedAfterDetection() {
        for (WireType format : FORMATS) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                WireContainerDepthLimitTest.writeNestedMaps(format.apply(bytes), 6);
                long end = bytes.writePosition();
                Wire wire = WireType.READ_ANY.apply(bytes);
                assertEquals(6, depth(wire.getValueIn().object()));

                bytes.readPositionRemaining(0, end);
                wire.maxDepth(5);
                assertThrows(format.toString(), IORuntimeException.class, () -> wire.getValueIn().object());

                bytes.readPositionRemaining(0, end);
                wire.maxDepth(6);
                assertEquals(6, depth(wire.getValueIn().object()));
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void limitAppliesToDocuments() {
        for (WireType format : FORMATS) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire reader = WireType.READ_ANY.apply(bytes);
                reader.maxDepth(5);
                try (DocumentContext none = reader.readingDocument()) {
                    assertEquals(false, none.isPresent());
                }
                Wire writer = format.apply(bytes);
                for (int levels : new int[]{5, 6, 5})
                    writer.writeDocument(false, out -> WireContainerDepthLimitTest.writeNestedMaps((Wire) out, levels));
                for (int levels : new int[]{5, 6, 5}) {
                    try (DocumentContext dc = reader.readingDocument()) {
                        assertEquals(true, dc.isPresent());
                        if (levels > 5)
                            assertThrows(format.toString(), IORuntimeException.class, () -> dc.wire().getValueIn().object());
                        else
                            assertEquals(format.toString(), levels, depth(dc.wire().getValueIn().object()));
                    }
                }
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void invalidLimitsAreRejected() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.READ_ANY.apply(bytes);
            assertThrows(IllegalArgumentException.class, () -> wire.maxDepth(0));
            assertEquals(AbstractWire.DEFAULT_MAX_DEPTH, wire.maxDepth());
        } finally {
            bytes.releaseLast();
        }
    }
}
