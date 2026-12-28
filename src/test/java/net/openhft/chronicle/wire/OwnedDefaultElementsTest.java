/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.core.util.CoreDynamicEnum;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class OwnedDefaultElementsTest {
    enum Flag {ON, OFF}

    // The constructor hands the same instances to every object, including the class template.
    static final EnumSet<Flag> SHARED_FLAGS = EnumSet.of(Flag.ON);
    static final Leg SHARED_LEG = new Leg();
    static final Venue LONDON = new Venue("LONDON");

    public static class Leg extends SelfDescribingMarshallable {
        int qty = 1;
    }

    static class Venue extends SelfDescribingMarshallable implements CoreDynamicEnum<Venue> {
        private final String name;

        Venue(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public int ordinal() {
            return -1;
        }
    }

    public static class Order extends SelfDescribingMarshallable {
        int id;
        EnumSet<Flag> flags = SHARED_FLAGS;
        Map<String, Leg> legsByName = new LinkedHashMap<>(Collections.singletonMap("x", SHARED_LEG));
        List<Leg> legs = new ArrayList<>(Collections.singletonList(SHARED_LEG));
        Leg[] legArray = {SHARED_LEG};
    }

    public static class Routed extends SelfDescribingMarshallable {
        int id;
        Venue venue = LONDON;
        List<Venue> venues = new ArrayList<>(Collections.singletonList(LONDON));
        Map<String, Venue> venuesByName = new LinkedHashMap<>(Collections.singletonMap("x", LONDON));
        Venue[] venueArray = {LONDON};
    }

    @SuppressWarnings("unchecked")
    private static <T extends SelfDescribingMarshallable> T read(T target, String text, boolean overwrite) {
        TextWire wire = TextWire.from(text);
        try {
            WireMarshaller.of((Class<T>) target.getClass()).readMarshallableDTOOrder(target, wire, overwrite);
            return target;
        } finally {
            wire.bytes().releaseLast();
        }
    }

    private static Order reset(Order order) {
        order.reset();
        return order;
    }

    @SuppressWarnings("java:S3415") // EnumSet.of(Flag.ON) is expected; SHARED_FLAGS is the mutable set under test.
    private static void assertIndependent(Order first, Order second) {
        first.flags.add(Flag.OFF);
        first.legsByName.get("x").qty = 2;
        first.legs.get(0).qty = 3;
        first.legArray[0].qty = 4;
        for (Order other : new Order[]{second, read(new Order(), "id: 7", true)}) {
            assertEquals(EnumSet.of(Flag.ON), other.flags);
            assertEquals(1, other.legsByName.get("x").qty);
            assertEquals(1, other.legs.get(0).qty);
            assertEquals(1, other.legArray[0].qty);
        }
        assertEquals(EnumSet.of(Flag.ON), SHARED_FLAGS);
        assertEquals(1, SHARED_LEG.qty);
    }

    @Test
    void omittedFieldsAreIndependent() {
        assertIndependent(read(new Order(), "id: 5", true), read(new Order(), "id: 6", true));
    }

    @Test
    void resetFieldsAreIndependent() {
        assertIndependent(reset(new Order()), reset(new Order()));
    }

    @Test
    void nullMapRestoresItsOwnValues() {
        String text = "legsByName: !!null \"\"";
        Order first = read(new Order(), text, false);
        Order second = read(new Order(), text, false);
        first.legsByName.get("x").qty = 2;
        assertEquals(1, second.legsByName.get("x").qty);
        assertEquals(1, SHARED_LEG.qty);
    }

    @Test
    void anOwnedEnumSetIsReused() {
        Order order = read(new Order(), "id: 5", true);
        EnumSet<Flag> owned = order.flags;
        assertNotSame(SHARED_FLAGS, owned);
        owned.add(Flag.OFF);
        read(order, "id: 6", true);
        assertSame(owned, order.flags);
        assertEquals(EnumSet.of(Flag.ON), owned);
    }

    @Test
    void dynamicEnumDefaultsKeepTheirIdentity() {
        Routed routed = read(new Routed(), "id: 5", true);
        assertSame(LONDON, routed.venue);
        assertSame(LONDON, routed.venues.get(0));
        assertSame(LONDON, routed.venuesByName.get("x"));
        assertSame(LONDON, routed.venueArray[0]);
    }
}
