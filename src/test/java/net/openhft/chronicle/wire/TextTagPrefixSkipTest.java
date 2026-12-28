/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextTagPrefixSkipTest {
    private static final String FIELDS = "desk: !Desk !Name LDN\nquantity: 17\n";

    @Test
    void textConsumesConsecutiveTagsInOneDispatch() {
        Bytes<?> input = Bytes.from(FIELDS);
        int[] calls = {0};
        try {
            Wire wire = new TextWire(input) {
                @Override
                protected TextValueIn createValueIn() {
                    return new TextValueIn() {
                        @Override
                        protected void consumeAny() {
                            calls[0]++;
                            super.consumeAny();
                        }
                    };
                }
            };
            wire.read("desk").skipValue();
            assertEquals(17, wire.read("quantity").int32());
            assertEquals(1, calls[0]);
        } finally {
            input.releaseLast();
        }
    }

    @Test
    void yamlConsumesConsecutiveTagsInOneDispatch() {
        Bytes<?> input = Bytes.from(FIELDS);
        int[] calls = {0};
        try {
            Wire wire = new YamlWire(input) {
                @Override
                protected TextValueIn createValueIn() {
                    return new TextValueIn() {
                        @Override
                        protected void consumeAny(int indent) {
                            calls[0]++;
                            super.consumeAny(indent);
                        }
                    };
                }
            };
            wire.read("desk").skipValue();
            assertEquals(17, wire.read("quantity").int32());
            assertEquals(1, calls[0]);
        } finally {
            input.releaseLast();
        }
    }

    @Test
    void textTypeLiteralLeavesTheFollowingField() {
        Bytes<?> input = Bytes.from("kind: !type String\nquantity: 17\n");
        try {
            TextWire wire = new TextWire(input);
            wire.read("kind").skipValue();
            assertEquals(17, wire.read("quantity").int32());
        } finally {
            input.releaseLast();
        }
    }
}
