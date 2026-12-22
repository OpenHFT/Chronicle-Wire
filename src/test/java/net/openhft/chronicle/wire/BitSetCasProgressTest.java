/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.ref.BinaryLongReference;
import net.openhft.chronicle.core.values.LongValue;
import net.openhft.chronicle.threads.Pauser;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BitSetCasProgressTest {
    @Test
    void scalarWordsRetryWithTheUpdatedValue() throws Exception {
        try (LongValueBitSet set = new LongValueBitSet(64)) {
            checkRetry(set, word -> set.set(word, 23));
        }
    }

    @Test
    void arrayWordsRetryWithTheUpdatedValue() throws Exception {
        try (LongArrayValueBitSet set = new LongArrayValueBitSet(64)) {
            checkRetry(set, word -> set.set(word, 23));
        }
    }

    @Test
    void scalarSetterWorksOnFirstUse() {
        try (LongValueBitSet set = new LongValueBitSet(64)) {
            checkFirstUse(word -> set.set(word, 23));
        }
    }

    @Test
    void arraySetterWorksOnFirstUse() {
        try (LongArrayValueBitSet set = new LongArrayValueBitSet(64)) {
            checkFirstUse(word -> set.set(word, 23));
        }
    }

    private static void checkFirstUse(Consumer<LongValue> setter) {
        Bytes<?> bytes = Bytes.allocateDirect(8);
        try (BinaryLongReference word = new BinaryLongReference()) {
            word.bytesStore(bytes, 0, 8);
            setter.accept(word);
            assertEquals(23L, word.getVolatileValue());
        } finally {
            bytes.releaseLast();
        }
    }

    private static void checkRetry(Object set, Consumer<LongValue> setter) throws Exception {
        AtomicInteger pauses = new AtomicInteger();
        AtomicInteger resets = new AtomicInteger();
        Field field = set.getClass().getDeclaredField("pauser");
        field.setAccessible(true);
        field.set(set, Proxy.newProxyInstance(Pauser.class.getClassLoader(), new Class<?>[]{Pauser.class},
                (proxy, method, args) -> {
                    if ("pause".equals(method.getName()))
                        pauses.incrementAndGet();
                    else if ("reset".equals(method.getName()))
                        resets.incrementAndGet();
                    else
                        throw new AssertionError(method);
                    return null;
                }));
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger current = new AtomicInteger(11);
        LongValue word = (LongValue) Proxy.newProxyInstance(LongValue.class.getClassLoader(),
                new Class<?>[]{LongValue.class}, (proxy, method, args) -> {
                    if ("getVolatileValue".equals(method.getName()))
                        return (long) current.get();
                    if (!"compareAndSwapValue".equals(method.getName()))
                        throw new AssertionError(method);
                    int attempt = attempts.incrementAndGet();
                    assertTrue(attempt <= 2, "unexpected retry");
                    assertEquals((long) current.get(), args[0]);
                    assertEquals(23L, args[1]);
                    if (attempt == 1) {
                        current.set(17);
                        return false;
                    }
                    current.set(23);
                    return true;
                });
        setter.accept(word);
        assertEquals(23, current.get());
        assertEquals(2, attempts.get());
        assertEquals(1, pauses.get());
        assertEquals(1, resets.get());
    }
}
