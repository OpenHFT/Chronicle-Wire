/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Characterises the current handling of numbers with a leading zero (see wire-faq.adoc).
 * This records current behaviour rather than committing to preserve every quirk.
 */
public class LeadingZeroNumberTest extends WireTestCommon {

    public static class Branch extends SelfDescribingMarshallable {
        long branch;
        Object any;
    }

    private static Branch read(WireType wireType, String number) {
        String doc = wireType == WireType.JSON
                ? "{\"branch\": " + number + ", \"any\": " + number + "}"
                : "{ branch: " + number + ", any: " + number + " }";
        return wireType.fromString(Branch.class, doc);
    }

    private static void check(WireType wireType, String number, long expectedLong, Object expectedObject) {
        Branch b = read(wireType, number);
        assertEquals(wireType + " " + number, expectedLong, b.branch);
        assertEquals(wireType + " " + number, expectedObject, b.any);
    }

    @Test
    public void textAndJsonDigitOnlyLeadingZeroTypedReadsAreDecimalButInferenceIsOctal() {
        for (WireType wireType : new WireType[]{WireType.TEXT, WireType.JSON}) {
            check(wireType, "010", 10, 8L);
            check(wireType, "0755", 755, 493L);
            check(wireType, "08", 8, 8.0);
            check(wireType, "019", 19, 19.0);
            check(wireType, "007", 7, 7L);
        }
    }

    @Test
    public void yamlIsOctal() {
        check(WireType.YAML_ONLY, "010", 8, 8L);
        check(WireType.YAML_ONLY, "0o17", 15, 15L);
        check(WireType.YAML_ONLY, "0755", 493, 493L);
        check(WireType.YAML_ONLY, "007", 7, 7L);
    }

    @Test
    public void yamlReadsSignedAndGroupedLeadingZerosAccordingToTheFieldType() {
        check(WireType.YAML_ONLY, "-010", -10, -8L);
        check(WireType.YAML_ONLY, "+010", 10, 8L);
        check(WireType.YAML_ONLY, "0_17", 17, 15L);
    }

    @Test
    public void yamlInvalidOctalTakesTheDefault() {
        expectException("Failed to read 'branch'");
        check(WireType.YAML_ONLY, "08", 0, 8.0);
    }
}
