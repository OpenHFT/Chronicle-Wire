/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.MethodReader;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class ConvertedTextWriterTest extends WireTestCommon {
    public interface Trades {
        void one(@LongConversion(Base85LongConverter.class) long code);
        void pair(int sequence, @LongConversion(Base85LongConverter.class) long code);
    }

    public interface HexQuotes {
        void code(@LongConversion(HexadecimalLongConverter.class) int code);
    }

    public static class Holder extends SelfDescribingMarshallable {
        @LongConversion(Base85LongConverter.class)
        long code;
        int quantity;
    }

    @Test
    void generatedWriterPreservesConvertedTextAndArgumentPosition() {
        checkEvents(false);
    }

    @Test
    void proxyWriterPreservesConvertedTextAndArgumentPosition() {
        checkEvents(true);
    }

    private void checkEvents(boolean proxy) {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = type.apply(bytes);
                Trades out = proxy ? proxy(wire, Trades.class) : wire.methodWriter(Trades.class);
                long id = Base85LongConverter.INSTANCE.parse("A,B");
                out.one(id);
                out.pair(42, id);
                List<String> events = new ArrayList<>();
                MethodReader in = wire.methodReader(new Trades() {
                    public void one(long code) {
                        events.add(Base85LongConverter.INSTANCE.asString(code));
                    }

                    public void pair(int sequence, long code) {
                        events.add(sequence + "/" + Base85LongConverter.INSTANCE.asString(code));
                    }
                });
                assertTrue(in.readOne());
                assertTrue(in.readOne());
                assertEquals(Arrays.asList("A,B", "42/A,B"), events);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void negativeIntKeepsItsUnsignedHexSpelling() {
        for (boolean proxy : new boolean[]{false, true}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = WireType.TEXT.apply(bytes);
                HexQuotes out = proxy ? proxy(wire, HexQuotes.class) : wire.methodWriter(HexQuotes.class);
                out.code(-1);
                assertTrue(bytes.toString().contains("code: ffffffff\n"), bytes::toString);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void reflectiveFieldsKeepYamlIndicatorsAndTheFollowingQuantity() {
        for (String value : new String[]{"&A", "*A", "?A", "%A", "@A", "- A", "!A", ">A"}) {
            Holder original = new Holder();
            original.code = Base85LongConverter.INSTANCE.parse(value);
            original.quantity = 17;
            for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML_ONLY, WireType.JSON_ONLY}) {
                Holder copy = type.fromString(Holder.class, type.asString(original));
                assertEquals(original.code, copy.code, value);
                assertEquals(original.quantity, copy.quantity, value);
            }
        }
    }

    private static <T> T proxy(Wire wire, Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                new TextMethodWriterInvocationHandler(type, () -> wire)));
    }
}
