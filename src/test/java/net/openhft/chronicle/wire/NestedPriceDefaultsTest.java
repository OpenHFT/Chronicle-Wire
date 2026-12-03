/*
 * Copyright 2013-2026 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.MethodReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

public class NestedPriceDefaultsTest {
    public static class Price extends SelfDescribingMarshallable {
        int ticks = -7;
    }

    public static class Quote extends SelfDescribingMarshallable {
        int id;
        Price price = new Price();

        public Quote() {
            price.ticks = -11;
        }
    }

    public interface Quotes {
        void quote(Quote value);
    }

    @Test
    void absentPriceRestoresTheEnclosingQuoteInitialiser() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.writeDocument(w -> w.writeEventName("quote").marshallable(q -> q.write("id").int32(1)));
            Quote present = new Quote();
            present.id = 2;
            present.price.ticks = 103;
            wire.writeDocument(w -> w.writeEventName("quote").marshallable(present));
            wire.writeDocument(w -> w.writeEventName("quote").marshallable(q -> q.write("id").int32(3)));

            List<Integer> ids = new ArrayList<>();
            List<Integer> ticks = new ArrayList<>();
            Quotes listener = value -> {
                ids.add(value.id);
                ticks.add(value.price.ticks);
            };
            try (MethodReader reader = wire.methodReader(listener)) {
                while (reader.readOne()) {
                    // All three records should be delivered.
                }
            }
            assertEquals(Arrays.asList(1, 2, 3), ids);
            assertEquals(Arrays.asList(-11, 103, -11), ticks);
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    void resetRestoresOwnedPriceAndDetachesAMissingPrice() {
        WireMarshaller<Quote> marshaller = WireMarshaller.of(Quote.class);
        Quote first = new Quote();
        Quote second = new Quote();
        Price original = first.price;
        first.price.ticks = 50;
        second.price = null;
        marshaller.reset(first);
        marshaller.reset(second);
        assertSame(original, first.price);
        assertNotSame(first.price, second.price);
        assertNotSame(marshaller.defaultValue().price, second.price);
        assertEquals(-11, first.price.ticks);
        assertEquals(-11, second.price.ticks);
        second.price.ticks = 99;
        assertEquals(-11, marshaller.defaultValue().price.ticks);
    }

    @Test
    void explicitPriceDetachesAnAliasedTemplateBeforeReading() {
        WireMarshaller<Quote> marshaller = WireMarshaller.of(Quote.class);
        Quote target = new Quote();
        target.price = marshaller.defaultValue().price;
        TextWire wire = TextWire.from("price: { ticks: 51 }");
        try {
            marshaller.readMarshallableDTOOrder(target, wire, true);
            assertEquals(51, target.price.ticks);
            assertEquals(-11, marshaller.defaultValue().price.ticks);
            assertNotSame(marshaller.defaultValue().price, target.price);
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void overlayKeepsOmittedPriceInDtoOrder() {
        Quote quote = new Quote();
        Price owned = quote.price;
        owned.ticks = 42;
        TextWire wire = TextWire.from("id: 3");
        try {
            WireMarshaller.of(Quote.class).readMarshallableDTOOrder(quote, wire, false);
            assertEquals(3, quote.id);
            assertSame(owned, quote.price);
            assertEquals(42, quote.price.ticks);
        } finally {
            wire.bytes().releaseLast();
        }
    }
}
