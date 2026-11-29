/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import net.openhft.chronicle.core.pool.ClassAliasPool;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * A quoted scalar without its closing quote must be reported as an unterminated quote,
 * rather than read silently, decoded as invalid UTF-8 or failing with an index of -1.
 */
public class UnterminatedQuoteTest extends WireTestCommon {

    static class Cfg extends SelfDescribingMarshallable {
        String host;
        int port;
        boolean tls;
    }

    static class Abc extends SelfDescribingMarshallable {
        String a;
        int b;
        String c;
    }

    private static String readS(WireType wireType, String text) {
        Bytes<?> bytes = Bytes.from(text);
        try {
            return wireType.apply(bytes).read("s").text();
        } finally {
            bytes.releaseLast();
        }
    }

    private static void assertUnterminated(WireType wireType, String text) {
        try {
            String s = readS(wireType, text);
            fail(wireType + " " + text + " -> '" + s + "'");
        } catch (IORuntimeException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Unterminated"));
        }
    }

    private static void assertUnterminatedDto(WireType wireType, String text) {
        try {
            Cfg cfg = wireType.fromString(Cfg.class, text);
            fail(wireType + " " + text + " -> " + cfg);
        } catch (IORuntimeException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Unterminated"));
        }
    }

    @Test
    public void textUnterminatedDoubleQuote() {
        assertUnterminated(WireType.TEXT, "s: \"abc");
    }

    @Test
    public void textUnterminatedSingleQuote() {
        assertUnterminated(WireType.TEXT, "s: 'abc");
    }

    @Test
    public void textEscapedClosingQuoteIsUnterminated() {
        assertUnterminated(WireType.TEXT, "s: \"abc\\\"");
    }

    @Test
    public void jsonUnterminatedDoubleQuote() {
        assertUnterminated(WireType.JSON, "\"s\": \"abc");
    }

    @Test
    public void yamlUnterminatedDoubleQuote() {
        assertUnterminated(WireType.YAML_ONLY, "s: \"abc");
    }

    @Test
    public void yamlUnterminatedSingleQuote() {
        assertUnterminated(WireType.YAML_ONLY, "s: 'abc");
    }

    @Test
    public void textDtoUnterminatedDoubleQuote() {
        assertUnterminatedDto(WireType.TEXT, "{ host: \"db1, port: 5432, tls: true }");
    }

    @Test
    public void textDtoUnterminatedSingleQuote() {
        assertUnterminatedDto(WireType.TEXT, "{ host: 'db1, port: 5432, tls: true }");
    }

    private static void assertUnterminatedKey(WireType wireType, String text) {
        try {
            Abc abc = wireType.fromString(Abc.class, text);
            fail(wireType + " " + text + " -> " + abc);
        } catch (IORuntimeException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Unterminated"));
        }
    }

    @Test
    public void textUnterminatedQuotedKey() {
        assertUnterminatedKey(WireType.TEXT, "{ a: x, \"b: 2 }");
    }

    @Test
    public void terminatedQuotedKeysStillRead() {
        for (WireType wireType : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            Abc abc = wireType.fromString(Abc.class, "{ a: x, \"b\": 2, 'c': z }");
            assertEquals(wireType.toString(), "x", abc.a);
            assertEquals(wireType.toString(), 2, abc.b);
            assertEquals(wireType.toString(), "z", abc.c);
        }
    }

    @Test
    public void terminatedQuotesStillRead() {
        for (WireType wireType : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            assertEquals("abc", readS(wireType, "s: \"abc\""));
            assertEquals("abc", readS(wireType, "s: 'abc'"));
            assertEquals("a\"b", readS(wireType, "s: \"a\\\"b\""));
            assertEquals("ab\\", readS(wireType, "s: \"ab\\\\\""));
            assertEquals("", readS(wireType, "s: \"\""));
        }
        assertEquals("it's", readS(WireType.YAML_ONLY, "s: 'it''s'"));
        assertEquals("abc", readS(WireType.JSON, "\"s\": \"abc\""));
        assertEquals("ab\\", readS(WireType.JSON, "\"s\": \"ab\\\\\""));
    }

    @Test
    public void terminatedDtoStillReads() {
        for (WireType wireType : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            Cfg cfg = wireType.fromString(Cfg.class, "{ host: \"db1\", port: 5432, tls: true }");
            assertEquals("db1", cfg.host);
            assertEquals(5432, cfg.port);
            assertTrue(cfg.tls);
            cfg = wireType.fromString(Cfg.class, "{ host: 'db\\\\1', port: 1 }");
            assertEquals(wireType.toString(), 1, cfg.port);
        }
    }
}
