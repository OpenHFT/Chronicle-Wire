/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.onoes.ExceptionHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The unknown-method warning must report the source index in a form that can be pasted back as a queue index.
public class UnknownMethodSourceIndexFormatTest {

    interface Api {
        void known(String s);
    }

    @AfterEach
    public void clearHistory() {
        MessageHistory.clear();
    }

    @NotNull
    private static String warningFor(long index) {
        final String[] out = new String[1];
        ExceptionHandler eh = new ExceptionHandler() {
            @Override
            public void on(@NotNull Logger logger, @Nullable String message, Throwable thrown) {
                out[0] = message;
            }

            @Override
            public boolean isEnabled(@NotNull Class<?> aClass) {
                return true;
            }
        };
        WireParselet parselet = VanillaMethodReaderBuilder.createDefaultParselet(eh, Api.class);
        VanillaMessageHistory history = new VanillaMessageHistory();
        history.addSourceDetails(true);
        history.addSource(2, index);
        MessageHistory.set(history);

        Wire wire = WireType.TEXT.apply(Bytes.allocateElasticOnHeap());
        try {
            wire.write("unknownMethod").text("x");
            StringBuilder key = new StringBuilder();
            ValueIn in = wire.read(key);
            parselet.accept(key, in);
            return out[0];
        } finally {
            wire.bytes().releaseLast();
        }
    }

    private static String indexText(String warning) {
        String marker = " from 2 at ";
        int start = warning.indexOf(marker);
        assertTrue(start >= 0, warning);
        start += marker.length();
        int end = warning.indexOf(' ', start);
        return end < 0 ? warning.substring(start) : warning.substring(start, end);
    }

    @Test
    public void sourceIndexIsPrefixedWith0x() {
        String warning = warningFor(0x511600000064L);
        assertEquals("0x511600000064", indexText(warning));
        assertEquals(0x511600000064L, (long) Long.decode(indexText(warning)));
    }

    @Test
    public void sourceIndexWithHexLettersDecodes() {
        String warning = warningFor(0x51ab12345678L);
        assertEquals(0x51ab12345678L, (long) Long.decode(indexText(warning)));
    }

    @Test
    public void warningRetainsSequenceHintAndFullIndexBits() {
        String warning = warningFor(0x5116FFFFFFFFL);
        assertTrue(warning.endsWith(" from 2 at 0x5116ffffffff ~ -1"), warning);
        String highBit = warningFor(Long.MIN_VALUE + 17);
        assertEquals(Long.MIN_VALUE + 17, Long.parseUnsignedLong(indexText(highBit).substring(2), 16));
        assertTrue(highBit.endsWith(" ~ 17"), highBit);
    }
}
