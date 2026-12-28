/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Text which isn't a whole number must not change the field after it.
 */
class TextWireUnreadableLongTest extends WireTestCommon {

    static class Item extends SelfDescribingMarshallable {
        long lots = -1;
        long quantity = -1;
        String text;
    }

    static class ShortItem extends SelfDescribingMarshallable {
        short lots = -1;
        long quantity = -1;
        String text;
    }

    @Test
    void fieldAfterTextWhichIsNotANumber() {
        for (String lots : new String[]{"many", "n/a", "null", "NaN", "abc def", "x12"}) {
            assertNextField(0, "{ lots: " + lots + ", quantity: 900, text: hi }");
            assertNextField(0, "lots: " + lots + "\nquantity: 900\ntext: hi\n");
        }
    }

    @Test
    void fieldAfterTextWhichStartsWithANumber() {
        for (String lots : new String[]{"12abc", "12.5.3", "12%"}) {
            assertNextField(12, "{ lots: " + lots + ", quantity: 900, text: hi }");
            assertNextField(12, "lots: " + lots + "\nquantity: 900\ntext: hi\n");
        }
    }

    @Test
    void lastInAMapping() {
        ShortItem item = Marshallable.fromString(ShortItem.class, "{ text: hi, quantity: 900, lots: many }");
        assertEquals(900, item.quantity);
        assertEquals("hi", item.text);
    }

    @Test
    void numbersAreUnchanged() {
        for (String lots : new String[]{"12", "12.5", "0xC", "1_2", "\"12\"", "'12'", "12 # a comment\n"}) {
            assertNextField(12, "{ lots: " + lots + ", quantity: 900, text: hi }".replace("\n,", "\n"));
        }
        Wire wire = WireType.TEXT.apply(Bytes.from("[ 1, 2,3 ]"));
        assertEquals("[1, 2, 3]", wire.getValueIn().list(Long.class).toString());
    }

    private static void assertNextField(long lots, String text) {
        Item item = WireType.TEXT.<Item>fromString(Item.class, text);
        assertEquals(lots, item.lots, text);
        assertEquals(900, item.quantity, text);
        assertEquals("hi", item.text, text);

        ShortItem shortItem = WireType.TEXT.<ShortItem>fromString(ShortItem.class, text);
        assertEquals(lots, shortItem.lots, text);
        assertEquals(900, shortItem.quantity, text);
        assertEquals("hi", shortItem.text, text);
    }
}
