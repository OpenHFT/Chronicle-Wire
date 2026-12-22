/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class UsePaddingDefaultTest {

    @Test
    void binaryAndDirectTextUseTheUnsetDefault() {
        assumeTrue(System.getProperty("wire.usePadding") == null);
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            assertFalse(WireType.BINARY.apply(bytes).usePadding());
            assertFalse(WireType.BINARY_LIGHT.apply(bytes).usePadding());
            assertFalse(new TextWire(bytes).usePadding());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void textJsonAndYamlFactoriesEnablePadding() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            assertTrue(WireType.TEXT.apply(bytes).usePadding());
            assertTrue(WireType.JSON.apply(bytes).usePadding());
            assertTrue(WireType.YAML.apply(bytes).usePadding());
        } finally {
            bytes.releaseLast();
        }
    }
}
