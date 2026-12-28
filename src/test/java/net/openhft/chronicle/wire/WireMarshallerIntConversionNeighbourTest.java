/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Verifies that unmarshalling an {@code int} field annotated with {@link LongConversion}
 * uses a 4-byte store ({@code unsafePutInt}) and does not overwrite adjacent {@code int} fields.
 */
public class WireMarshallerIntConversionNeighbourTest extends WireTestCommon {

    static class AdjacentIntHolder extends SelfDescribingMarshallable {
        int neighbourBefore = 0x55AA55AA;
        @LongConversion(Base85LongConverter.class)
        int converted = 12345;
        int neighbourAfter = 0x12345678;
    }

    @Test
    public void textAndBinaryRoundTripPreserveNeighbourInts() {
        AdjacentIntHolder source = new AdjacentIntHolder();
        source.neighbourBefore = 0x55AA55AA;
        source.converted = 987654;
        source.neighbourAfter = 0x12345678;

        for (WireType wireType : new WireType[]{WireType.TEXT, WireType.BINARY_LIGHT}) {
            Wire wire = wireType.apply(Bytes.allocateElasticOnHeap(256));
            wire.getValueOut().marshallable(source);

            AdjacentIntHolder target = new AdjacentIntHolder();
            target.neighbourBefore = 0xCAFEBABE;
            target.converted = 0;
            target.neighbourAfter = 0xDEADBEEF;

            // Deserialize via readMarshallable; only 'converted' is updated if omitted or present
            wire.getValueIn().marshallable(target);
            assertEquals("Failed for " + wireType, source.neighbourBefore, target.neighbourBefore);
            assertEquals("Failed for " + wireType, source.converted, target.converted);
            assertEquals("Failed for " + wireType, source.neighbourAfter, target.neighbourAfter);
        }

        // Deserialize ONLY 'converted' into an object with sentinel neighbour values in both TEXT and BINARY_LIGHT
        for (WireType wireType : new WireType[]{WireType.TEXT, WireType.BINARY_LIGHT}) {
            Wire onlyConverted = wireType.apply(Bytes.allocateElasticOnHeap(128));
            onlyConverted.getValueOut().marshallable((WriteMarshallable) w -> {
                if (wireType == WireType.TEXT) {
                    w.write("converted").text(Base85LongConverter.INSTANCE.asString(424242));
                } else {
                    w.write("converted").int64(424242);
                }
            });

            AdjacentIntHolder sentinel = new AdjacentIntHolder();
            sentinel.neighbourBefore = 0x55AA55AA;
            sentinel.converted = -1;
            sentinel.neighbourAfter = 0x12345678;
            onlyConverted.getValueIn().marshallable(sentinel);

            assertEquals("Failed single-field " + wireType, 424242, sentinel.converted);
            assertEquals("Clobbered neighbourBefore on " + wireType, 0x55AA55AA, sentinel.neighbourBefore);
            assertEquals("Clobbered neighbourAfter on " + wireType, 0x12345678, sentinel.neighbourAfter);
        }
    }
}
