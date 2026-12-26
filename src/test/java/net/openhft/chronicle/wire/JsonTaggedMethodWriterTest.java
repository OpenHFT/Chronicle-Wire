/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.BytesStore;
import net.openhft.chronicle.bytes.MethodReader;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A generated method writer writes {@code Bytes} and {@code BytesStore} arguments with {@code text()},
 * so {@link JSONWire#tagBinary(boolean)} does not wrap them. Other byte values in a message are wrapped.
 */
class JsonTaggedMethodWriterTest extends WireTestCommon {
    private static final byte[] BINARY = {1, 2, 3, -1};
    private static final String PLAIN = "\"\\u0001\\u0002\\u0003\\u00FF\"";
    private static final String TAGGED = "{\"@!binary\":\"AQID/w==\"}";

    public interface Payloads {
        void bytes(Bytes<?> value);

        void store(BytesStore<?, ?> value);

        void array(byte[] value);

        void untyped(Object value);

        void named(String name, Bytes<?> value);

        void dto(Holder value);
    }

    public static class Holder extends SelfDescribingMarshallable {
        Bytes<?> payload;
    }

    @Test
    void onlyArgumentsWrittenAsTextStayUnwrapped() {
        assertEquals("{\"bytes\":" + PLAIN + "}", write(w -> w.bytes(Bytes.wrapForRead(BINARY))));
        assertEquals("{\"store\":" + PLAIN + "}", write(w -> w.store(BytesStore.wrap(BINARY))));
        assertEquals("{\"named\":[\"a\"," + PLAIN + " ]}", write(w -> w.named("a", Bytes.wrapForRead(BINARY))));

        assertEquals("{\"array\":" + TAGGED + "}", write(w -> w.array(BINARY)));
        assertEquals("{\"untyped\":" + TAGGED + "}", write(w -> w.untyped(Bytes.wrapForRead(BINARY))));
        Holder holder = new Holder();
        holder.payload = Bytes.wrapForRead(BINARY);
        assertEquals("{\"dto\":{\"payload\":" + TAGGED + "}}", write(w -> w.dto(holder)));
    }

    @Test
    void methodReaderRecoversEveryByteValueFromBothForms() {
        byte[] all = new byte[256];
        for (int i = 0; i < all.length; i++)
            all[i] = (byte) i;

        assertArrayEquals(all, read(write(w -> w.bytes(Bytes.wrapForRead(all)))));
        assertArrayEquals(all, read(write(w -> w.store(BytesStore.wrap(all)))));
        assertArrayEquals(all, read(write(w -> w.named("a", Bytes.wrapForRead(all)))));
        assertArrayEquals(all, read(write(w -> w.array(all))));

        assertArrayEquals(BINARY, read("{\"bytes\":" + TAGGED + "}"));
        assertArrayEquals(BINARY, read("{\"store\":" + TAGGED + "}"));
        assertArrayEquals(BINARY, read("{\"named\":[\"a\"," + TAGGED + " ]}"));
    }

    private static String write(Consumer<Payloads> call) {
        Bytes<?> json = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = new JSONWire(json).tagBinary(true).trimFirstCurly(false).useTextDocuments();
            Payloads writer = wire.methodWriter(Payloads.class);
            assertFalse(Proxy.isProxyClass(writer.getClass()), "expected a generated writer");
            call.accept(writer);
            return json.toString();
        } finally {
            json.releaseLast();
        }
    }

    private static byte[] read(String json) {
        Bytes<?> input = Bytes.from(json);
        List<byte[]> received = new ArrayList<>();
        try {
            Wire wire = new JSONWire(input).trimFirstCurly(false).useTextDocuments();
            MethodReader reader = wire.methodReader(new Payloads() {
                @Override
                public void bytes(Bytes<?> value) {
                    received.add(value.toByteArray());
                }

                @Override
                public void store(BytesStore<?, ?> value) {
                    received.add(value.toByteArray());
                }

                @Override
                public void array(byte[] value) {
                    received.add(value);
                }

                @Override
                public void untyped(Object value) {
                    fail("unexpected untyped");
                }

                @Override
                public void named(String name, Bytes<?> value) {
                    assertEquals("a", name);
                    received.add(value.toByteArray());
                }

                @Override
                public void dto(Holder value) {
                    fail("unexpected dto");
                }
            });
            assertTrue(reader.readOne());
            assertEquals(1, received.size());
            return received.get(0);
        } finally {
            input.releaseLast();
        }
    }
}
