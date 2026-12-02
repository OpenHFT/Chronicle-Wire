/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.BytesStore;
import net.openhft.chronicle.bytes.PointerBytesStore;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Covers DefaultValueIn branches for bytes/text and primitive defaults.
 */
public class DefaultValueInAdditionalCasesTest extends WireTestCommon {

    @Test
    public void missingByteFieldUsesTheDefaultReadWindow() {
        Bytes<?> document = Bytes.from("next: 17\n");
        Bytes<?> defaults = Bytes.allocateElasticDirect(32);
        Bytes<?> copy = Bytes.allocateElasticOnHeap();
        PointerBytesStore view = new PointerBytesStore();
        try {
            defaults.append("xxEURyy");
            defaults.readPosition(2);
            defaults.readLimit(5);
            WireKey key = defaultByteField(defaults);
            Wire wire = WireType.TEXT.apply(document);
            wire.read(key).bytes(copy);
            wire.read(key).bytesSet(view);
            assertEquals("EUR", copy.toString());
            assertEquals(copy.readRemaining(), view.readRemaining());
            assertEquals("EUR", view.to8bitString());
            assertEquals(2, defaults.readPosition());
            assertEquals(17, wire.read("next").int32());
        } finally {
            view.releaseLast();
            copy.releaseLast();
            defaults.releaseLast();
            document.releaseLast();
        }
    }

    @Test
    public void consumedDefaultSuppliesAnEmptyView() {
        Bytes<?> document = Bytes.from("next: 17\n");
        Bytes<?> defaults = Bytes.allocateDirect(4);
        PointerBytesStore view = new PointerBytesStore();
        try {
            defaults.writeInt(17);
            Wire wire = WireType.TEXT.apply(document);
            WireKey key = defaultByteField(defaults);
            wire.read(key).bytesSet(view);
            assertEquals(4, view.readRemaining());
            defaults.readSkip(4);
            wire.read(key).bytesSet(view);
            assertEquals(0, view.readRemaining());
            assertEquals(17, wire.read("next").int32());
        } finally {
            view.releaseLast();
            defaults.releaseLast();
            document.releaseLast();
        }
    }

    private static WireKey defaultByteField(Bytes<?> defaults) {
        return new WireKey() {
            @Override
            public CharSequence name() {
                return "currency";
            }

            @Override
            public Object defaultValue() {
                return defaults;
            }
        };
    }

    @Test
    public void bytesTextAndMatchBranches() {
        TextWire tw = TextWire.from("");
        DefaultValueIn dvi = new DefaultValueIn(tw);

        // bytes/text from non-null default
        Bytes<?> src = Bytes.wrapForRead("hello".getBytes());
        dvi.defaultValue = (BytesStore<?, ?>) src;
        Bytes<?> out = Bytes.allocateElasticOnHeap(16);
        assertSame(out, dvi.textTo(out));
        assertEquals("hello", out.toString());

        final boolean[] match = {false};
        dvi.bytesMatch(src, b -> match[0] = b);
        assertTrue(match[0]);

        // bytesSet with null default (non-null requires direct memory address)
        PointerBytesStore pbs = new PointerBytesStore();
        dvi.defaultValue = null;
        assertSame(dvi.wireIn(), dvi.bytesSet(pbs));
    }

    @Test
    public void primitiveDefaultsAreZeroWhenNull() {
        TextWire tw = TextWire.from("");
        DefaultValueIn dvi = new DefaultValueIn(tw);
        dvi.defaultValue = null;

        final int[] gotI = {1};
        dvi.int32(gotI, (arr, v) -> arr[0] = v);
        assertEquals(0, gotI[0]);

        final long[] gotL = {1};
        dvi.int64(gotL, (arr, v) -> arr[0] = v);
        assertEquals(0L, gotL[0]);

        final float[] gotF = {1f};
        dvi.float32(gotF, (arr, v) -> arr[0] = v);
        assertEquals(0f, gotF[0], 0f);
    }

    @Test
    public void bytesArrayAccessor() {
        TextWire tw = TextWire.from("");
        DefaultValueIn dvi = new DefaultValueIn(tw);
        byte[] data = new byte[]{1, 2, 3};
        dvi.defaultValue = data;
        byte[] using = new byte[3];
        assertArrayEquals(data, dvi.bytes(using));
    }
}
