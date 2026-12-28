/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Numbers next to each other in a JSON array have to stay separate values when copied to a text format.
 */
class JSONWireCopyNumbersTest extends WireTestCommon {

    private static Object copyAndRead(String json, WireType wireType) {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        new JSONWire(Bytes.from(json)).copyTo(wireType.apply(bytes));
        return wireType.apply(bytes).getValueIn().object();
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY"})
    void numbersInAnArrayStaySeparate(WireType wireType) {
        assertEquals("{px=[10, 20, 30], n=4}", "" + copyAndRead("{\"px\":[10,20,30],\"n\":4}", wireType));
        assertEquals("{px=[1.5, -2.5]}", "" + copyAndRead("{\"px\":[1.5,-2.5]}", wireType));
        assertEquals("{px=[[1, 2], [3, 4]]}", "" + copyAndRead("{\"px\":[[1,2],[3,4]]}", wireType));
        assertEquals("{px=[{a=1, b=2}, 3, x, 4]}", "" + copyAndRead("{\"px\":[{\"a\":1,\"b\":2},3,\"x\",4]}", wireType));
        assertEquals("[1, 2]", "" + copyAndRead("[1,2]", wireType));
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY"})
    void numbersInFieldsAreUnchanged(WireType wireType) {
        assertEquals("{a=1, b=2.5, c={d=3, e=4}}", "" + copyAndRead("{\"a\":1,\"b\":2.5,\"c\":{\"d\":3,\"e\":4}}", wireType));
    }

    @Test
    void jsonToYaml() {
        assertEquals("px: [\n" +
                        "  10,\n" +
                        "  20\n" +
                        "]\n" +
                        "n: 4\n",
                new WireTypeConverter().jsonToYaml("{\"px\":[10,20],\"n\":4}").toString());
    }
}
