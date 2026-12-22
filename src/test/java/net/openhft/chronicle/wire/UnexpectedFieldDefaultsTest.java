/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A class that overrides unexpectedField is read by {@link WireMarshallerForUnexpectedFields},
 * which must restore omitted fields without sharing them, as {@link WireMarshaller} does.
 */
class UnexpectedFieldDefaultsTest {
    enum Flag {ON, OFF}

    // The constructor hands the same instances to every object, including the class template.
    static final EnumSet<Flag> SHARED_FLAGS = EnumSet.of(Flag.ON);
    static final List<Integer> SHARED_NUMBERS = new ArrayList<>(Collections.singletonList(1));
    static final List<String> SHARED_NAMES = new ArrayList<>(Collections.singletonList("a"));
    static final Set<Integer> SHARED_SET = new LinkedHashSet<>(Collections.singletonList(1));
    static final Map<String, Integer> SHARED_MAP = new LinkedHashMap<>(Collections.singletonMap("a", 1));
    static final Leg SHARED_LEG = new Leg();

    public static class Leg extends SelfDescribingMarshallable {
        int qty = 1;
    }

    abstract static class Lenient extends SelfDescribingMarshallable {
        int id;
        transient int unexpected;

        @Override
        public void unexpectedField(Object event, ValueIn valueIn) {
            unexpected++;
            valueIn.skipValue();
        }
    }

    public static class Order extends Lenient {
        EnumSet<Flag> flags = SHARED_FLAGS;
        List<Integer> numbers = SHARED_NUMBERS;
        List<String> names = SHARED_NAMES;
        Set<Integer> numberSet = SHARED_SET;
        Map<String, Integer> numbersByName = SHARED_MAP;
    }

    public static class Basket extends Lenient {
        List<Leg> legs = new ArrayList<>(Collections.singletonList(SHARED_LEG));
        Map<String, Leg> legsByName = new LinkedHashMap<>(Collections.singletonMap("x", SHARED_LEG));
        Leg[] legArray = {SHARED_LEG};
    }

    // Has its own readMarshallable and writeMarshallable, and reset() restores max to 1.
    public static class Limits extends AbstractMarshallableCfg {
        int max = 1;

        Limits max(int max) {
            this.max = max;
            return this;
        }
    }

    public static class Settings extends Lenient {
        Limits limits = new Limits().max(5);
    }

    private static <T extends Lenient> T read(T target, String text) {
        TextWire wire = TextWire.from(text);
        try {
            target.readMarshallable(wire);
            return target;
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    void omittedContainersAreIndependent() {
        Order first = read(new Order(), "id: 5\nother: x");
        Order second = read(new Order(), "id: 6");
        assertEquals(5, first.id);
        assertEquals(1, first.unexpected);

        assertNotSame(first.flags, second.flags);
        assertNotSame(first.numbers, second.numbers);
        assertNotSame(first.names, second.names);
        assertNotSame(first.numberSet, second.numberSet);
        assertNotSame(first.numbersByName, second.numbersByName);

        first.flags.add(Flag.OFF);
        first.numbers.add(9);
        first.names.add("b");
        first.numberSet.add(9);
        first.numbersByName.put("b", 9);
        for (Order other : new Order[]{second, read(new Order(), "id: 7")}) {
            assertEquals(EnumSet.of(Flag.ON), other.flags);
            assertEquals(Collections.singletonList(1), other.numbers);
            assertEquals(Collections.singletonList("a"), other.names);
            assertEquals(Collections.singleton(1), other.numberSet);
            assertEquals(Collections.singletonMap("a", 1), other.numbersByName);
        }
    }

    @Test
    void elementsOfOmittedContainersAreIndependent() {
        Basket first = read(new Basket(), "id: 5");
        Basket second = read(new Basket(), "id: 6");
        assertNotSame(first.legs.get(0), second.legs.get(0));
        assertNotSame(first.legsByName.get("x"), second.legsByName.get("x"));
        assertNotSame(first.legArray[0], second.legArray[0]);

        first.legs.get(0).qty = 2;
        first.legsByName.get("x").qty = 3;
        first.legArray[0].qty = 4;
        for (Basket other : new Basket[]{second, read(new Basket(), "id: 7")}) {
            assertEquals(1, other.legs.get(0).qty);
            assertEquals(1, other.legsByName.get("x").qty);
            assertEquals(1, other.legArray[0].qty);
        }
        assertEquals(1, SHARED_LEG.qty);
    }

    @Test
    void ownedContainersAreReused() {
        Order order = read(new Order(), "id: 5");
        List<Integer> numbers = order.numbers;
        EnumSet<Flag> flags = order.flags;
        numbers.add(9);
        flags.add(Flag.OFF);
        read(order, "id: 6");
        assertSame(numbers, order.numbers);
        assertSame(flags, order.flags);
        assertEquals(Collections.singletonList(1), numbers);
        assertEquals(EnumSet.of(Flag.ON), flags);
    }

    @Test
    void omittedNestedObjectKeepsTheValuesSetByTheEnclosingClass() {
        Settings settings = read(new Settings(), "id: 5");
        assertEquals(5, settings.id);
        assertEquals(5, settings.limits.max);
    }
}
