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
 * Verifies the {@link WireIn#maxDepth()} and {@link WireIn#maxDepth(int)} fluent API
 * across {@code TEXT}, {@code YAML_ONLY}, {@code JSON_ONLY}, and {@code BINARY} readers.
 */
public class WireContainerDepthLimitApiTest extends WireTestCommon {

    private static final WireType[] FORMATS = {
            WireType.TEXT,
            WireType.YAML_ONLY,
            WireType.JSON_ONLY,
            WireType.BINARY
    };

    @Test
    public void fluentSetterRejectsNonPositiveValuesAndOverridesPerReaderLimit() {
        for (WireType format : FORMATS) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire reader = format.apply(bytes);
                assertEquals(AbstractWire.DEFAULT_MAX_DEPTH, reader.maxDepth());
                assertThrows(IllegalArgumentException.class, () -> reader.maxDepth(0));
                assertThrows(IllegalArgumentException.class, () -> reader.maxDepth(-1));
                assertThrows(IllegalArgumentException.class, () -> reader.maxDepth(Integer.MIN_VALUE));
                assertEquals(AbstractWire.DEFAULT_MAX_DEPTH, reader.maxDepth());

                reader.maxDepth(5);
                assertEquals(5, reader.maxDepth());
            } finally {
                bytes.releaseLast();
            }

            Bytes<?> ok = Bytes.allocateElasticOnHeap();
            Bytes<?> tooDeep = Bytes.allocateElasticOnHeap();
            try {
                WireContainerDepthLimitTest.writeNestedMaps(format.apply(ok), 5);
                Wire readerOk = format.apply(ok);
                readerOk.maxDepth(5);
                assertEquals(5, WireContainerDepthLimitTest.measureMapDepth(readerOk.getValueIn().object()));

                WireContainerDepthLimitTest.writeNestedMaps(format.apply(tooDeep), 6);
                Wire readerTooDeep = format.apply(tooDeep);
                readerTooDeep.maxDepth(5);
                assertThrows("format=" + format,
                        IORuntimeException.class, () -> readerTooDeep.getValueIn().object());
            } finally {
                ok.releaseLast();
                tooDeep.releaseLast();
            }
        }
    }
}
