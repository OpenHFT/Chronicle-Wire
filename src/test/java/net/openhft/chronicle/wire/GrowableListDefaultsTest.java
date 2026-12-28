/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GrowableListDefaultsTest {

    public static class Order extends SelfDescribingMarshallable {
        List<String> venues = Arrays.asList("LON", "NYC");
        List<Integer> levels = Collections.unmodifiableList(new LinkedList<>(Arrays.asList(1, 2)));
        List<String> names = Collections.unmodifiableList(Arrays.asList("a"));
        List<Integer> sizes = Arrays.asList(3, 4);
        int after;
    }

    public static class ImmutableViewsOrder extends SelfDescribingMarshallable {
        List<String> empty = Collections.emptyList();
        List<String> single = Collections.singletonList("seed");
        Set<String> tags = Collections.singleton("t0");
        Map<String, String> attrs = Collections.singletonMap("k0", "v0");
        List<String> mutableList = new ArrayList<>(Collections.singletonList("m0"));
        Map<String, String> mutableMap = new LinkedHashMap<>(Collections.singletonMap("mk", "mv"));
        int seq;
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

    @Test
    @SuppressWarnings("unchecked")
    void singletonEmptyAndImmutableCollectionAndMapDefaultsAreReplacedCleanly() throws Exception {
        ImmutableViewsOrder target = new ImmutableViewsOrder();
        // When running on JDK 9+, also seed with java.util.ImmutableCollections via reflection (Java 8 source-safe)
        try {
            target.single = (List<String>) List.class.getMethod("of", Object.class).invoke(null, "j9");
            target.tags = (Set<String>) Set.class.getMethod("of", Object.class).invoke(null, "s9");
            target.attrs = (Map<String, String>) Map.class.getMethod("of", Object.class, Object.class).invoke(null, "k9", "v9");
        } catch (NoSuchMethodException ignored) {
            // JDK 8 runtime
        }
        TextWire wire = TextWire.from("empty: [a, b], single: [c], tags: [t1, t2], attrs: { k1: v1 }");
        try {
            target.readMarshallable(wire);
        } finally {
            wire.bytes().releaseLast();
        }
        assertEquals(Arrays.asList("a", "b"), target.empty);
        assertEquals(Collections.singletonList("c"), target.single);
        assertEquals(new LinkedHashSet<>(Arrays.asList("t1", "t2")), target.tags);
        assertEquals(Collections.singletonMap("k1", "v1"), target.attrs);
        assertEquals(ArrayList.class, target.empty.getClass());
        assertEquals(ArrayList.class, target.single.getClass());
        assertEquals(LinkedHashSet.class, target.tags.getClass());
        assertEquals(LinkedHashMap.class, target.attrs.getClass());

        // Verify actual non-default copied contents, source independence, and mutable destination reuse
        ImmutableViewsOrder copyDst = new ImmutableViewsOrder();
        target.copyTo(copyDst);
        assertEquals(Arrays.asList("a", "b"), copyDst.empty);
        assertEquals(Collections.singletonList("c"), copyDst.single);
        assertEquals(new LinkedHashSet<>(Arrays.asList("t1", "t2")), copyDst.tags);
        assertEquals(Collections.singletonMap("k1", "v1"), copyDst.attrs);
        assertNotSame(target.empty, copyDst.empty);
        assertNotSame(target.attrs, copyDst.attrs);

        // Mutating source after copyTo must not affect destination
        target.empty.add("mutated-src");
        target.attrs.put("k2", "v2");
        assertEquals(Arrays.asList("a", "b"), copyDst.empty);
        assertEquals(Collections.singletonMap("k1", "v1"), copyDst.attrs);

        // Subsequent copyTo onto already-mutable destination reuses its container instances in-place
        List<String> reusedList = copyDst.empty;
        Set<String> reusedSet = copyDst.tags;
        Map<String, String> reusedMap = copyDst.attrs;
        target.copyTo(copyDst);
        assertSame(reusedList, copyDst.empty);
        assertSame(reusedSet, copyDst.tags);
        assertSame(reusedMap, copyDst.attrs);
        assertEquals(Arrays.asList("a", "b", "mutated-src"), copyDst.empty);
        assertEquals(2, copyDst.attrs.size());

        // Absent fields (!read.isPresent()) must de-alias shared WireMarshaller default templates
        ImmutableViewsOrder template = (ImmutableViewsOrder) WireMarshaller.WIRE_MARSHALLER_CL.get(ImmutableViewsOrder.class).defaultValue();
        ImmutableViewsOrder aliased = new ImmutableViewsOrder();
        aliased.mutableList = template.mutableList;
        aliased.mutableMap = template.mutableMap;
        TextWire partial = TextWire.from("seq: 9");
        try {
            aliased.readMarshallable(partial);
        } finally {
            partial.bytes().releaseLast();
        }
        assertNotSame(template.mutableList, aliased.mutableList);
        assertNotSame(template.mutableMap, aliased.mutableMap);
        aliased.mutableList.add("only-local");
        aliased.mutableMap.put("local", "1");
        assertEquals(Collections.singletonList("m0"), template.mutableList);
        assertEquals(Collections.singletonMap("mk", "mv"), template.mutableMap);
    }
}
