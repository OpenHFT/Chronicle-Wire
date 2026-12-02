/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FormattedCommentTest extends WireTestCommon {
    @Test
    void multilineNotesUseOneSpacePerLineEnding() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = type.apply(bytes);
                wire.write("sample").int32(3);
                wire.writeComment("London\r\nParis\nTokyo\r");
                wire.write("quantity").int32(17);
                assertEquals("sample: 3\n# London Paris Tokyo \nquantity: 17\n", bytes.toString());
                assertEquals(3, wire.read("sample").int32());
                assertEquals(17, wire.read("quantity").int32());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    static class Quote extends SelfDescribingMarshallable {
        @Comment("desk %s")
        String desk;
        int quantity;
    }

    @Test
    void annotatedNotePreservesFieldTextAndFollowingQuantity() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Quote quote = new Quote();
                quote.desk = "London\r\nTokyo";
                quote.quantity = 11;
                Wire wire = type.apply(bytes);
                wire.getValueOut().marshallable(quote);
                assertTrue(bytes.toString().contains("# desk London Tokyo\n"), bytes::toString);
                Quote copy = new Quote();
                wire.getValueIn().marshallable(copy);
                assertEquals(quote.desk, copy.desk);
                assertEquals(quote.quantity, copy.quantity);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    void plainAndEmptyCommentsKeepTheirSpelling() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = type.apply(bytes);
                wire.writeComment("London Tokyo");
                wire.writeComment("");
                assertEquals("# London Tokyo\n# \n", bytes.toString());
            } finally {
                bytes.releaseLast();
            }
        }
    }
}
