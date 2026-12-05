/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

/**
 * Verifies that {@link WireMarshaller} copies non-{@code byte[]} array defaults into
 * receiver-owned arrays on omitted fields and resets without aliasing the shared template.
 */
public class ArrayDefaultsTest extends WireTestCommon {

    public static class Snapshot extends SelfDescribingMarshallable {
        int[] levels = {1, 2};
        long[] timestamps = {10L, 20L};
        double[] weights = {0.25, 0.75};
        String[] tags = {"a", "b"};
        int[] optional;
    }

    public static class PairedArrays extends SelfDescribingMarshallable {
        int[] bids = {11};
        int[] asks = {22};
    }

    @Test
    public void omittedArrayFieldsRestoreReceiverOwnedDefaultsWithoutAliasing() {
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = WireType.BINARY.apply(bytes);
            wire.getValueOut().marshallable(out -> { });
            wire.getValueOut().marshallable(out -> out
                    .write("levels").sequence(seq -> {
                        seq.int32(9);
                        seq.int32(8);
                        seq.int32(7);
                    })
                    .write("tags").sequence(seq -> seq.text("x")));
            wire.getValueOut().marshallable(out -> { });
            wire.getValueOut().marshallable(out -> { });

            Snapshot first = new Snapshot();
            int[] firstOriginalLevels = first.levels;
            String[] firstOriginalTags = first.tags;

            // 1. Omitted fields allocate fresh receiver-owned copies so any prior alias is detached.
            wire.getValueIn().marshallable(first);
            assertNotSame(firstOriginalLevels, first.levels);
            assertNotSame(firstOriginalTags, first.tags);
            assertArrayEquals(new int[]{1, 2}, first.levels);
            assertArrayEquals(new long[]{10L, 20L}, first.timestamps);
            assertArrayEquals(new double[]{0.25, 0.75}, first.weights, 0.0);
            assertArrayEquals(new String[]{"a", "b"}, first.tags);

            // 2. Present fields replace arrays with new lengths.
            wire.getValueIn().marshallable(first);
            assertArrayEquals(new int[]{9, 8, 7}, first.levels);
            assertArrayEquals(new String[]{"x"}, first.tags);

            // 3. Subsequent omitted fields restore receiver-owned copies, not the shared template.
            wire.getValueIn().marshallable(first);
            assertArrayEquals(new int[]{1, 2}, first.levels);
            assertArrayEquals(new String[]{"a", "b"}, first.tags);

            Snapshot second = new Snapshot();
            wire.getValueIn().marshallable(second);
            assertNotSame(first.levels, second.levels);
            assertNotSame(first.timestamps, second.timestamps);
            assertNotSame(first.weights, second.weights);
            assertNotSame(first.tags, second.tags);

            // Mutating the first receiver must not corrupt the marshaller template or the second receiver.
            first.levels[0] = 99;
            first.timestamps[0] = 999L;
            first.weights[0] = 9.5;
            first.tags[0] = "mutated";

            WireMarshaller<Snapshot> marshaller = WireMarshaller.of(Snapshot.class);
            assertArrayEquals(new int[]{1, 2}, marshaller.defaultValue().levels);
            assertArrayEquals(new long[]{10L, 20L}, marshaller.defaultValue().timestamps);
            assertArrayEquals(new double[]{0.25, 0.75}, marshaller.defaultValue().weights, 0.0);
            assertArrayEquals(new String[]{"a", "b"}, marshaller.defaultValue().tags);
            assertArrayEquals(new int[]{1, 2}, second.levels);
            assertArrayEquals(new String[]{"a", "b"}, second.tags);
            assertEquals(bytes.readLimit(), bytes.readPosition());
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void resetDetachesExplicitlySharedDefaultsAndPreservesDefaultInstance() {
        WireMarshaller<Snapshot> marshaller = WireMarshaller.of(Snapshot.class);
        Snapshot defaults = marshaller.defaultValue();
        int[] defaultLevels = defaults.levels;
        String[] defaultTags = defaults.tags;

        // Resetting the default instance itself must leave its arrays intact.
        marshaller.reset(defaults);
        assertSame(defaultLevels, defaults.levels);
        assertSame(defaultTags, defaults.tags);
        assertArrayEquals(new int[]{1, 2}, defaults.levels);
        assertArrayEquals(new String[]{"a", "b"}, defaults.tags);

        // Resetting a receiver whose fields point directly to the default arrays must detach them.
        Snapshot target = new Snapshot();
        target.levels = defaultLevels;
        target.tags = defaultTags;
        target.optional = new int[]{42};

        marshaller.reset(target);
        assertNotSame(defaultLevels, target.levels);
        assertNotSame(defaultTags, target.tags);
        assertArrayEquals(new int[]{1, 2}, target.levels);
        assertArrayEquals(new String[]{"a", "b"}, target.tags);
        assertNull(target.optional);

        target.levels[1] = -1;
        target.tags[1] = "changed";
        assertArrayEquals(new int[]{1, 2}, defaults.levels);
        assertArrayEquals(new String[]{"a", "b"}, defaults.tags);
    }

    @Test
    public void resetAllocatesFreshArraysForOwnedNullAndMismatchedTargets() {
        WireMarshaller<Snapshot> marshaller = WireMarshaller.of(Snapshot.class);
        Snapshot target = new Snapshot();
        int[] priorLevels = new int[]{7, 8};
        target.levels = priorLevels;
        target.timestamps = null;
        target.weights = new double[]{5.0};

        marshaller.reset(target);
        // Existing same-length arrays must not be mutated in place in case another reference aliases them.
        assertNotSame(priorLevels, target.levels);
        assertArrayEquals(new int[]{7, 8}, priorLevels);
        assertArrayEquals(new int[]{1, 2}, target.levels);
        assertNotSame(marshaller.defaultValue().timestamps, target.timestamps);
        assertArrayEquals(new long[]{10L, 20L}, target.timestamps);
        assertNotSame(marshaller.defaultValue().weights, target.weights);
        assertArrayEquals(new double[]{0.25, 0.75}, target.weights, 0.0);
    }

    @Test
    public void resetDetachesCrossFieldAliasedArrays() {
        WireMarshaller<PairedArrays> marshaller = WireMarshaller.of(PairedArrays.class);
        PairedArrays receiver = new PairedArrays();
        int[] shared = receiver.bids;
        receiver.asks = shared;

        marshaller.reset(receiver);
        assertArrayEquals(new int[]{11}, receiver.bids);
        assertArrayEquals(new int[]{22}, receiver.asks);
        assertNotSame(receiver.bids, receiver.asks);
        assertNotSame(shared, receiver.bids);
        assertNotSame(shared, receiver.asks);
        assertNotSame(marshaller.defaultValue().bids, receiver.bids);
        assertNotSame(marshaller.defaultValue().asks, receiver.asks);

        receiver.bids[0] = 99;
        assertArrayEquals(new int[]{22}, receiver.asks);
        assertArrayEquals(new int[]{11}, marshaller.defaultValue().bids);
        assertArrayEquals(new int[]{22}, marshaller.defaultValue().asks);
    }

    @Test
    public void resetDetachesCrossTemplateAliasedArraysWithoutCorruptingDefaults() {
        WireMarshaller<PairedArrays> marshaller = WireMarshaller.of(PairedArrays.class);
        PairedArrays defaults = marshaller.defaultValue();
        PairedArrays receiver = new PairedArrays();
        receiver.bids = defaults.asks;

        marshaller.reset(receiver);
        assertArrayEquals(new int[]{11}, receiver.bids);
        assertArrayEquals(new int[]{22}, receiver.asks);
        assertNotSame(defaults.bids, receiver.bids);
        assertNotSame(defaults.asks, receiver.bids);
        assertNotSame(defaults.asks, receiver.asks);
        assertArrayEquals(new int[]{11}, defaults.bids);
        assertArrayEquals(new int[]{22}, defaults.asks);

        PairedArrays second = new PairedArrays();
        second.bids = new int[]{0};
        second.asks = new int[]{0};
        marshaller.reset(second);
        assertArrayEquals(new int[]{11}, second.bids);
        assertArrayEquals(new int[]{22}, second.asks);
        assertNotSame(receiver.bids, second.bids);
        assertNotSame(receiver.asks, second.asks);
    }
}
