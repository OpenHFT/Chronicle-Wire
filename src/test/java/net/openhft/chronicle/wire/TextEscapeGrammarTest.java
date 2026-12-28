/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextEscapeGrammarTest {
    private static final String BAD = "private-value" + '\\' + "u00G1";

    @Test
    void textValidatesSingleQuotedValuesAndLeavesPlainValuesLiteral() {
        assertEquals(BAD, readValue(WireType.TEXT, BAD));
        IORuntimeException failure = assertThrows(IORuntimeException.class,
                () -> readValue(WireType.TEXT, "'" + BAD + "'"));
        assertTrue(failure.getMessage().contains("index"));
        assertFalse(failure.getMessage().contains("private-value"));
    }

    @Test
    void yamlSingleQuotedValuesPreserveBackslashes() {
        assertEquals(BAD, readValue(WireType.YAML_ONLY, "'" + BAD + "'"));
        assertThrows(IORuntimeException.class, () -> readValue(WireType.YAML_ONLY, "\"" + BAD + "\""));
    }

    @Test
    void textFieldNamesValidateEscapesInEachQuotingStyle() {
        for (String key : new String[]{BAD, "'" + BAD + "'", "\"" + BAD + "\""}) {
            assertThrows(IORuntimeException.class, () -> readFieldName(WireType.TEXT, key), key);
        }
    }

    @Test
    void jsonAndYamlQuotedKeysDecodeSupplementaryCharacters() {
        for (WireType type : new WireType[]{WireType.JSON, WireType.YAML_ONLY}) {
            assertEquals("x" + new String(Character.toChars(0x1f600)), readFieldName(type, "\"x\\U0001F600\""));
            assertThrows(IORuntimeException.class, () -> readFieldName(type, "\"" + BAD + "\""));
        }
    }

    @Test
    void quotedCsvFieldsShareTheTextEscapeRules() {
        CSVWire csv = CSVWire.from("id,value\nrow,\"" + BAD + "\"\n");
        try {
            ValueIn rowValue = csv.readEventName(new StringBuilder());
            ReadMarshallable reader = row -> row.read("value").text();
            assertThrows(IORuntimeException.class, () -> rowValue.marshallable(reader));
        } finally {
            csv.bytes().releaseLast();
        }
    }

    @Test
    void eightDigitEscapesCanRepresentAnyBmpCodeUnit() {
        for (int value : new int[]{0, 0xd800, 0xffff}) {
            String escaped = String.format(java.util.Locale.ROOT, "\\U%08X", value);
            assertEquals(Character.toString((char) value), readValue(WireType.TEXT, "\"" + escaped + "\""));
        }
        String face = new String(Character.toChars(0x1f600));
        assertEquals(face, readValue(WireType.JSON, "\"\\uD83D\\uDE00\""));
    }

    private static String readFieldName(WireType type, String key) {
        Bytes<?> bytes = Bytes.from(key + ": 1\n");
        try {
            StringBuilder name = new StringBuilder();
            type.apply(bytes).read(name);
            return name.toString();
        } finally {
            bytes.releaseLast();
        }
    }

    private static String readValue(WireType type, String value) {
        Bytes<?> bytes = Bytes.from((type == WireType.JSON ? "\"s\"" : "s") + ": " + value + "\n");
        try {
            return type.apply(bytes).read("s").text();
        } finally {
            bytes.releaseLast();
        }
    }
}
