/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.io.IORuntimeException;
import org.junit.Test;

import java.util.function.Consumer;

import static org.junit.Assert.*;

/**
 * Verifies that copying input to another format applies the nested container limit,
 * and that copying to the same format still passes the bytes through.
 */
public class WireCopyDepthLimitTest extends WireTestCommon {

    private static final int LIMIT = AbstractWire.DEFAULT_MAX_DEPTH;

    private static final WireType[][] COPIES = {
            {WireType.BINARY_LIGHT, WireType.TEXT},
            {WireType.BINARY_LIGHT, WireType.YAML_ONLY},
            {WireType.BINARY_LIGHT, WireType.JSON},
            {WireType.YAML_ONLY, WireType.JSON},
            {WireType.YAML_ONLY, WireType.BINARY_LIGHT},
            {WireType.JSON, WireType.TEXT},
            {WireType.JSON, WireType.BINARY_LIGHT},
    };

    private static void write(WireOut wire, int depth, boolean maps) {
        write(wire.write("m"), depth, maps);
    }

    private static void write(ValueOut out, int depth, boolean maps) {
        if (depth == 0)
            out.int32(1);
        else if (maps)
            out.marshallable(w -> write(w.write("n"), depth - 1, true));
        else
            out.sequence(v -> write(v, depth - 1, false));
    }

    private static void copy(WireType from, WireType to, Consumer<Bytes<?>> writer, Consumer<String> check) {
        Bytes<?> in = Bytes.allocateElasticOnHeap();
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        try {
            writer.accept(in);
            from.apply(in).copyTo(to.apply(out));
            check.accept(out.toString());
        } finally {
            in.releaseLast();
            out.releaseLast();
        }
    }

    private static void assertTooDeep(String message, Runnable copy) {
        IORuntimeException e = assertThrows(message, IORuntimeException.class, copy::run);
        assertEquals(message, "Maximum container nesting depth (" + LIMIT + ") exceeded", e.getMessage());
    }

    @Test
    public void copyAcceptsTheLimitAndRejectsOneMore() {
        for (WireType[] pair : COPIES) {
            for (boolean maps : new boolean[]{true, false}) {
                String message = pair[0] + " to " + pair[1] + (maps ? " maps" : " sequences");
                copy(pair[0], pair[1], b -> write(pair[0].apply(b), LIMIT, maps),
                        s -> assertFalse(message, s.isEmpty()));
                for (int depth : new int[]{LIMIT + 1, 3000})
                    assertTooDeep(message + " " + depth, () ->
                            copy(pair[0], pair[1], b -> b.write(nested(pair[0], depth, maps)), s -> {
                            }));
            }
        }
    }

    // Built directly, as writing deep input also uses the stack.
    private static byte[] nested(WireType type, int depth, boolean maps) {
        if (type != WireType.BINARY_LIGHT) {
            boolean json = type == WireType.JSON;
            StringBuilder sb = new StringBuilder(json ? "\"m\": " : "m: ");
            for (int i = 0; i < depth; i++)
                sb.append(maps ? json ? "{ \"n\": " : "{ n: " : "[ ");
            sb.append('1');
            for (int i = 0; i < depth; i++)
                sb.append(maps ? " }" : " ]");
            return sb.append(json ? "" : "\n").toString().getBytes();
        }
        int header = maps ? 7 : 5;
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            bytes.writeUnsignedByte(BinaryWireCode.FIELD_NAME0 + 1).append('m');
            for (int i = depth - 1; i >= 0; i--) {
                bytes.writeUnsignedByte(BinaryWireCode.BYTES_LENGTH32).writeUnsignedInt(i * (long) header + header - 5 + 1);
                if (maps)
                    bytes.writeUnsignedByte(BinaryWireCode.FIELD_NAME0 + 1).append('n');
            }
            return bytes.writeUnsignedByte(1).toByteArray();
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void asTextOfDeepBinaryIsRejected() {
        Bytes<?> in = Bytes.allocateElasticOnHeap();
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        try {
            in.write(nested(WireType.BINARY_LIGHT, 3000, true));
            assertTooDeep("asText", () -> Wires.asText(WireType.BINARY_LIGHT.apply(in), out));
        } finally {
            in.releaseLast();
            out.releaseLast();
        }
    }

    @Test
    public void copyUsesTheLimitOfTheReaderAndUnwinds() {
        Bytes<?> in = Bytes.allocateElasticOnHeap();
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        try {
            for (WireType from : new WireType[]{WireType.BINARY_LIGHT, WireType.YAML_ONLY}) {
                in.clear();
                in.write(nested(from, 5, true));
                Wire reader = from.apply(in);
                reader.maxDepth(4);
                assertThrows(IORuntimeException.class, () -> reader.copyTo(WireType.JSON.apply(out)));

                Wire raised = from.apply(in.readPosition(0));
                raised.maxDepth(5);
                out.clear();
                raised.copyTo(WireType.JSON.apply(out));
                assertEquals(5, out.toString().chars().filter(c -> c == '}').count());

                // Containers beside each other do not add up
                in.clear();
                from.apply(in).write("m").sequence(v -> {
                    for (int i = 0; i < 20; i++)
                        write(v, 3, true);
                });
                Wire siblings = from.apply(in);
                siblings.maxDepth(4);
                out.clear();
                siblings.copyTo(WireType.JSON.apply(out));
                assertEquals(60, out.toString().chars().filter(c -> c == '}').count());
            }
        } finally {
            in.releaseLast();
            out.releaseLast();
        }
    }

    @Test
    public void repeatedTypePrefixesDoNotOverflowTheStack() {
        ignoreException("Unable to copy object safely, message will not be repeated");
        int count = 20_000;
        for (WireType to : new WireType[]{WireType.TEXT, WireType.JSON})
            assertTooDeep("binary to " + to, () -> copy(WireType.BINARY_LIGHT, to, b -> {
                for (int i = 0; i < count; i++)
                    b.writeUnsignedByte(BinaryWireCode.TYPE_PREFIX).writeUtf8("NoSuchType");
                b.writeUnsignedByte(1);
            }, s -> {
            }));
        assertTooDeep("yaml", () -> copy(WireType.YAML_ONLY, WireType.JSON, b -> {
            b.append("m: ");
            for (int i = 0; i < count; i++)
                b.append("!NoSuchType ");
            b.append("1\n");
        }, s -> {
        }));
        assertTooDeep("json", () -> copy(WireType.JSON, WireType.TEXT, b -> {
            b.append("\"m\":");
            for (int i = 0; i < count; i++)
                b.append("{\"@NoSuchType\":");
            b.append('1');
            for (int i = 0; i < count; i++)
                b.append('}');
        }, s -> {
        }));
    }

    @Test
    public void repeatedEventObjectMarkersDoNotOverflowTheStack() {
        Bytes<?> in = Bytes.allocateElasticOnHeap();
        Bytes<?> out = Bytes.allocateElasticOnHeap();
        try {
            for (int i = 0; i < 20_000; i++)
                in.writeUnsignedByte(BinaryWireCode.EVENT_OBJECT);
            in.writeUnsignedByte(1);
            assertTooDeep("copy", () -> WireType.BINARY_LIGHT.apply(in).copyTo(WireType.TEXT.apply(out)));
            in.readPosition(0);
            assertTooDeep("read", () -> WireType.BINARY_LIGHT.apply(in).read("m"));
        } finally {
            in.releaseLast();
            out.releaseLast();
        }
    }

    @Test
    public void aTypedValueBeyondTheLimitIsNotDropped() {
        for (int depth : new int[]{LIMIT - 1, LIMIT}) {
            Consumer<Bytes<?>> writer = b -> writeAround(WireType.BINARY_LIGHT.apply(b).write("m"), depth);
            if (depth < LIMIT)
                copy(WireType.BINARY_LIGHT, WireType.TEXT, writer, s -> assertTrue(s, s.contains("value: 77")));
            else
                assertTooDeep("typed", () -> copy(WireType.BINARY_LIGHT, WireType.TEXT, writer, s -> {
                }));
        }
    }

    private static void writeAround(ValueOut out, int depth) {
        if (depth == 0)
            out.object(new Leaf(77));
        else
            out.marshallable(w -> writeAround(w.write("n"), depth - 1));
    }

    @Test
    public void copyToTheSameFormatIsNotLimited() {
        for (WireType type : new WireType[]{WireType.TEXT, WireType.YAML_ONLY, WireType.JSON, WireType.BINARY_LIGHT}) {
            byte[] input = nested(type, 3000, true);
            Bytes<?> in = Bytes.wrapForRead(input);
            Bytes<?> out = Bytes.allocateElasticOnHeap();
            try {
                type.apply(in).copyTo(type.apply(out));
                assertArrayEquals(type.toString(), input, out.toByteArray());
            } finally {
                in.releaseLast();
                out.releaseLast();
            }
        }
    }

    static class Leaf extends BytesInBinaryMarshallable {
        int value;

        Leaf(int value) {
            this.value = value;
        }
    }
}
