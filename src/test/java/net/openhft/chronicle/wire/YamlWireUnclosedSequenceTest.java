/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.Test;

import static org.junit.Assert.fail;

public class YamlWireUnclosedSequenceTest extends WireTestCommon {

    @Test(timeout = 3000)
    public void copyToRejectsUnclosedNestedSequenceWithoutLooping() {
        YamlWire src = new YamlWire(Bytes.from("[["));
        BinaryWire dst = new BinaryWire(Bytes.allocateElasticOnHeap());
        try {
            src.copyTo(dst);
            fail("Expected IORuntimeException");
        } catch (IORuntimeException expected) {
            // expected
        }
    }
}
