/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.wire.internal.MethodWriterClassNameGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Generated class names and case-insensitive field matching must not depend on the default locale.
 * Under a Turkish locale {@code "I".toLowerCase()} is a dotless i (U+0131).
 */
public class LocaleIndependentNamesTest {

    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    private Locale saved;

    @BeforeEach
    public void setTurkishLocale() {
        saved = Locale.getDefault();
        Locale.setDefault(TURKISH);
    }

    @AfterEach
    public void restoreLocale() {
        Locale.setDefault(saved);
    }

    @Test
    public void methodWriterClassNameIsAsciiUnderTurkishLocale() {
        String name = new MethodWriterClassNameGenerator().getClassName(
                Collections.singleton(TurkishListener.class), null, false, false, WireType.BINARY_LIGHT, false);
        assertEquals("LocaleIndependentNamesTestTurkishListenerBinarylightMethodWriter", name);
        for (WireType wt : new WireType[]{WireType.BINARY, WireType.FIELDLESS_BINARY}) {
            String n = new MethodWriterClassNameGenerator().getClassName(
                    Collections.singleton(TurkishListener.class), null, false, false, wt, false);
            assertTrue(n.chars().allMatch(c -> c < 128), n);
        }
    }

    @Test
    public void binaryMethodWriterIsGeneratedUnderTurkishLocale() {
        Wire wire = WireType.BINARY_LIGHT.apply(Bytes.allocateElasticOnHeap());
        try {
            TurkishListener writer = wire.methodWriter(TurkishListener.class);
            assertFalse(Proxy.isProxyClass(writer.getClass()), writer.getClass().getName());
            writer.say("hi");
        } finally {
            wire.bytes().releaseLast();
        }
    }

    @Test
    public void caseInsensitiveFieldMatchUnderTurkishLocale() {
        // TurkishDto is used only here, so its marshaller is first built under the Turkish locale.
        WireMarshaller<?> wm = WireMarshaller.WIRE_MARSHALLER_CL.get(TurkishDto.class);
        assertTrue(wm instanceof WireMarshallerForUnexpectedFields, wm.getClass().getName());
        assertNotNull(((WireMarshallerForUnexpectedFields<?>) wm).fieldMap.get("userid"));

        for (String in : new String[]{"{ userId: abc }", "{ userid: abc }", "{ USERID: abc }"}) {
            TurkishDto dto = WireType.YAML_ONLY.fromString(TurkishDto.class, in);
            assertEquals("abc", dto.userId, in);
            assertEquals(0, dto.unexpected, in);
        }
    }

    public interface TurkishListener {
        void say(String text);
    }

    public static class TurkishDto extends SelfDescribingMarshallable {
        String userId;
        transient int unexpected;

        @Override
        public void unexpectedField(Object event, ValueIn valueIn) {
            unexpected++;
            valueIn.skipValue();
        }
    }
}
