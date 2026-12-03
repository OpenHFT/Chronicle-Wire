/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GrowableListDefaultsTest {

    public static class Order extends SelfDescribingMarshallable {
        List<String> venues = Arrays.asList("LON", "NYC");
        List<Integer> levels = Collections.unmodifiableList(new LinkedList<>(Arrays.asList(1, 2)));
        List<String> names = Collections.unmodifiableList(Arrays.asList("a"));
        List<Integer> sizes = Arrays.asList(3, 4);
        int after;
    }

    @Test
    void presentFieldsReplaceTheFourViewsAndReadTheFollowingField() {
        Order order = new Order();
        List<String> original = order.venues;
        read(order, "venues: [PAR], levels: [5], names: [], sizes: [6], after: 17");
        assertEquals(Collections.singletonList("PAR"), order.venues);
        assertEquals(Collections.singletonList(5), order.levels);
        assertTrue(order.names.isEmpty());
        assertEquals(Collections.singletonList(6), order.sizes);
        assertEquals(17, order.after);
        assertGrowable(order);
        assertEquals(Arrays.asList("LON", "NYC"), original);
    }

    @Test
    void absentFieldsRestorePrivateGrowableConstructorValues() {
        Order order = new Order();
        Order template = WireMarshaller.of(Order.class).defaultValue();
        order.names = template.names;
        order.levels = template.levels;
        read(order, "after: 23");
        assertEquals(Arrays.asList("LON", "NYC"), order.venues);
        assertEquals(Arrays.asList(1, 2), order.levels);
        assertEquals(Collections.singletonList("a"), order.names);
        assertEquals(Arrays.asList(3, 4), order.sizes);
        assertEquals(23, order.after);
        assertGrowable(order);
        order.venues.clear();
        order.levels.clear();
        assertEquals(Arrays.asList("LON", "NYC"), template.venues);
        assertEquals(Arrays.asList(1, 2), template.levels);
    }

    @Test
    void nextReadReusesTheReplacementAndLeavesOtherReceiversAlone() {
        Order first = new Order();
        Order other = new Order();
        read(first, "after: 1");
        List<String> owned = first.venues;
        read(first, "venues: [], levels: [], names: [], sizes: [], after: 2");
        assertSame(owned, first.venues);
        assertTrue(owned.isEmpty());
        read(first, "after: 3");
        assertSame(owned, first.venues);
        owned.add("PAR");
        assertEquals(Arrays.asList("LON", "NYC"), other.venues);
    }

    private static void read(Order order, String text) {
        TextWire wire = TextWire.from(text);
        try {
            order.readMarshallable(wire);
        } finally {
            wire.bytes().releaseLast();
        }
    }

    private static void assertGrowable(Order order) {
        for (List<?> list : Arrays.asList(order.venues, order.levels, order.names, order.sizes))
            assertEquals(ArrayList.class, list.getClass());
        order.venues.add("Z");
        assertEquals("Z", order.venues.remove(order.venues.size() - 1));
        order.levels.add(99);
        assertEquals(Integer.valueOf(99), order.levels.remove(order.levels.size() - 1));
        order.names.add("Z");
        assertEquals("Z", order.names.remove(order.names.size() - 1));
        order.sizes.add(99);
        assertEquals(Integer.valueOf(99), order.sizes.remove(order.sizes.size() - 1));
    }
}
