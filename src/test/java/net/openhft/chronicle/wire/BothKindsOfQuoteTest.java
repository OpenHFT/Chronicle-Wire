/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.wire.converter.ShortText;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Text which has both a single and a double quote, or starts with $ and has a quote, needs to be quoted and escaped.
 */
class BothKindsOfQuoteTest extends WireTestCommon {

    static class Item extends SelfDescribingMarshallable {
        String text;
        @ShortText
        long id;
        int quantity;
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY", "JSON"})
    void textAndTheFieldAfterItAreRead(WireType wireType) {
        for (String text : new String[]{"5'10\"", "A\"B'C", "'\"", "\"A'", "it's \"ok\"", "$'", "$'A", "$A'", "A'B", "A\"B"}) {
            Item item = new Item();
            item.text = text;
            item.quantity = 5;
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            Wire wire = wireType.apply(bytes);
            wire.write("item").object(Item.class, item);
            String written = bytes.toString();

            Item read = wire.read("item").object(Item.class);

            assertEquals(text, read.text, written);
            assertEquals(5, read.quantity, written);
        }
    }

    @ParameterizedTest
    @EnumSource(value = WireType.class, names = {"TEXT", "YAML_ONLY", "JSON"})
    void convertedLongAndTheFieldAfterItAreRead(WireType wireType) {
        for (String text : new String[]{"A\"B'C", "$'", "$'A"}) {
            Item item = new Item();
            item.id = ShortText.INSTANCE.parse(text);
            item.quantity = 5;
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            Wire wire = wireType.apply(bytes);
            wire.write("item").object(Item.class, item);
            String written = bytes.toString();

            Item read = wire.read("item").object(Item.class);

            assertEquals(text, ShortText.INSTANCE.asString(read.id), written);
            assertEquals(5, read.quantity, written);
        }
    }
}
