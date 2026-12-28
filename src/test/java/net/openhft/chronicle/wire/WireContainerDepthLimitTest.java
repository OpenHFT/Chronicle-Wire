/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.io.IORuntimeException;
import net.openhft.chronicle.core.onoes.ExceptionKey;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Verifies per-reader nested container depth limits across {@code TEXT},
 * {@code YAML_ONLY}, {@code JSON_ONLY}, and {@code BINARY} wire readers.
 */
public class WireContainerDepthLimitTest extends WireTestCommon {

    private static final String MAX_DEPTH_PROPERTY = "wire.maxDepth";
    private static final int DEFAULT_MAX_DEPTH = 128;

    private static final WireType[] FORMATS = {
            WireType.TEXT,
            WireType.YAML_ONLY,
            WireType.JSON_ONLY,
            WireType.BINARY
    };

    private String previousMaxDepth;

    @Before
    public void saveProperty() {
        previousMaxDepth = System.getProperty(MAX_DEPTH_PROPERTY);
        System.clearProperty(MAX_DEPTH_PROPERTY);
    }

    @After
    public void restoreProperty() {
        if (previousMaxDepth == null)
            System.clearProperty(MAX_DEPTH_PROPERTY);
        else
            System.setProperty(MAX_DEPTH_PROPERTY, previousMaxDepth);
    }

    static void writeNestedMaps(WireOut wire, int depth) {
        writeNestedMapValue(wire.getValueOut(), depth);
    }

    private static void writeNestedMapValue(ValueOut out, int remaining) {
        if (remaining == 1) {
            out.marshallable(w -> w.write("v").int32(42));
        } else {
            out.marshallable(w -> writeNestedMapValue(w.write("n"), remaining - 1));
        }
    }

    static void writeNestedSequences(WireOut wire, int depth) {
        writeNestedSeqValue(wire.getValueOut(), depth);
    }

    private static void writeNestedSeqValue(ValueOut out, int remaining) {
        if (remaining == 1) {
            out.sequence(null, (ignored, seqOut) -> seqOut.int32(7));
        } else {
            out.sequence(null, (ignored, seqOut) -> writeNestedSeqValue(seqOut, remaining - 1));
        }
    }

    static Node buildNodeChain(int depth) {
        Node head = new Node(depth);
        Node curr = head;
        for (int i = depth - 1; i >= 1; i--) {
            curr.next = new Node(i);
            curr = curr.next;
        }
        return head;
    }

    static int measureMapDepth(Object obj) {
        int depth = 0;
        Object curr = obj;
        while (curr instanceof Map) {
            depth++;
            Map<?, ?> m = (Map<?, ?>) curr;
            if (m.containsKey("n"))
                curr = m.get("n");
            else
                break;
        }
        return depth;
    }

    static int measureListDepth(Object obj) {
        int depth = 0;
        Object curr = obj;
        while (curr instanceof List) {
            depth++;
            List<?> l = (List<?>) curr;
            if (!l.isEmpty() && l.get(0) instanceof List)
                curr = l.get(0);
            else
                break;
        }
        return depth;
    }

    static int measureNodeDepth(Node node) {
        int depth = 0;
        Node curr = node;
        while (curr != null) {
            depth++;
            curr = curr.next;
        }
        return depth;
    }

    @Test
    public void nestedMapsSucceedAt128AndFailAt129AcrossAllFormats() {
        for (WireType format : FORMATS) {
            // Depth 128 succeeds cleanly
            Bytes<?> bytes128 = Bytes.allocateElasticOnHeap();
            try {
                writeNestedMaps(format.apply(bytes128), DEFAULT_MAX_DEPTH);
                Wire reader = format.apply(bytes128);
                Object parsed = reader.getValueIn().object();
                assertEquals("format=" + format, DEFAULT_MAX_DEPTH, measureMapDepth(parsed));
            } finally {
                bytes128.releaseLast();
            }

            // Depth 129 throws IORuntimeException (not StackOverflowError)
            Bytes<?> bytes129 = Bytes.allocateElasticOnHeap();
            try {
                writeNestedMaps(format.apply(bytes129), DEFAULT_MAX_DEPTH + 1);
                Wire reader = format.apply(bytes129);
                IORuntimeException ex = assertThrows("format=" + format,
                        IORuntimeException.class, () -> reader.getValueIn().object());
                assertTrue("Unexpected message for " + format + ": " + ex.getMessage(),
                        ex.getMessage().contains("128"));

                // Reader depth counter unwound cleanly and can read another valid message
                reader.clear();
                writeNestedMaps(format.apply(bytes129), 3);
                Object recovered = reader.getValueIn().object();
                assertEquals(3, measureMapDepth(recovered));
            } finally {
                bytes129.releaseLast();
            }
        }
    }

    @Test
    public void nestedSequencesSucceedAt128AndFailAt129AcrossAllFormats() {
        for (WireType format : FORMATS) {
            Bytes<?> bytes128 = Bytes.allocateElasticOnHeap();
            try {
                writeNestedSequences(format.apply(bytes128), DEFAULT_MAX_DEPTH);
                Object parsed = format.apply(bytes128).getValueIn().object();
                assertEquals("format=" + format, DEFAULT_MAX_DEPTH, measureListDepth(parsed));
            } finally {
                bytes128.releaseLast();
            }

            Bytes<?> bytes129 = Bytes.allocateElasticOnHeap();
            try {
                writeNestedSequences(format.apply(bytes129), DEFAULT_MAX_DEPTH + 1);
                IORuntimeException ex = assertThrows("format=" + format,
                        IORuntimeException.class, () -> format.apply(bytes129).getValueIn().object());
                assertTrue("Unexpected message for " + format + ": " + ex.getMessage(),
                        ex.getMessage().contains("128"));
            } finally {
                bytes129.releaseLast();
            }
        }
    }

    @Test
    public void nestedMarshallablesSucceedAt128AndFailAt129AcrossAllFormats() {
        ignoreException("Pool capacity exceeded");
        for (WireType format : new WireType[]{WireType.TEXT, WireType.YAML_ONLY, WireType.BINARY}) {
            Bytes<?> bytes128 = Bytes.allocateElasticOnHeap();
            try {
                format.apply(bytes128).getValueOut().marshallable(buildNodeChain(DEFAULT_MAX_DEPTH));
                Node parsed = new Node();
                format.apply(bytes128).getValueIn().marshallable(parsed);
                assertEquals("format=" + format, DEFAULT_MAX_DEPTH, measureNodeDepth(parsed));
            } finally {
                bytes128.releaseLast();
            }

            Bytes<?> bytes129 = Bytes.allocateElasticOnHeap();
            try {
                format.apply(bytes129).getValueOut().marshallable(buildNodeChain(DEFAULT_MAX_DEPTH + 1));
                Node parsed = new Node();
                assertThrows("format=" + format,
                        IORuntimeException.class, () -> format.apply(bytes129).getValueIn().marshallable(parsed));
            } finally {
                bytes129.releaseLast();
            }
        }

        // Untyped JSONWire emits one JSON object per marshallable (128 succeeds, 129 fails)
        Bytes<?> json128 = Bytes.allocateElasticOnHeap();
        try {
            new JSONWire(json128).useTypes(false).getValueOut().marshallable(buildNodeChain(DEFAULT_MAX_DEPTH));
            Node parsed = new Node();
            new JSONWire(json128).useTypes(false).getValueIn().marshallable(parsed);
            assertEquals(DEFAULT_MAX_DEPTH, measureNodeDepth(parsed));
        } finally {
            json128.releaseLast();
        }
        Bytes<?> json129 = Bytes.allocateElasticOnHeap();
        try {
            new JSONWire(json129).useTypes(false).getValueOut().marshallable(buildNodeChain(DEFAULT_MAX_DEPTH + 1));
            Node parsed = new Node();
            assertThrows(IORuntimeException.class,
                    () -> new JSONWire(json129).useTypes(false).getValueIn().marshallable(parsed));
        } finally {
            json129.releaseLast();
        }

        // JSON_ONLY (useTypes=true) wraps nested typed objects in {"@Type":{...}} (2 JSON objects per nested node)
        Bytes<?> typedOk = Bytes.allocateElasticOnHeap();
        try {
            WireType.JSON_ONLY.apply(typedOk).getValueOut().marshallable(buildNodeChain(64));
            Node parsed = new Node();
            WireType.JSON_ONLY.apply(typedOk).getValueIn().marshallable(parsed);
            assertEquals(64, measureNodeDepth(parsed));
        } finally {
            typedOk.releaseLast();
        }
        Bytes<?> typedTooDeep = Bytes.allocateElasticOnHeap();
        try {
            WireType.JSON_ONLY.apply(typedTooDeep).getValueOut().marshallable(buildNodeChain(65));
            Node parsed = new Node();
            assertThrows(IORuntimeException.class,
                    () -> WireType.JSON_ONLY.apply(typedTooDeep).getValueIn().marshallable(parsed));
        } finally {
            typedTooDeep.releaseLast();
        }
    }

    @Test
    public void sequentialSiblingContainersBeyond200NeverAccumulateDepth() {
        int siblings = 250;
        System.setProperty(MAX_DEPTH_PROPERTY, "4");
        for (WireType format : FORMATS) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            try {
                Wire writer = format.apply(bytes);
                writer.getValueOut().sequence(null, (ignored, seqOut) -> {
                    for (int i = 0; i < siblings; i++) {
                        final int idx = i;
                        seqOut.marshallable(m -> m.write("i").int32(idx));
                    }
                });

                Wire reader = format.apply(bytes);
                List<Integer> read = new ArrayList<>(siblings);
                reader.getValueIn().sequence(read, (list, v) -> {
                    while (v.hasNextSequenceItem()) {
                        Map<?, ?> entry = v.marshallableAsMap(String.class, Object.class);
                        list.add(((Number) entry.get("i")).intValue());
                    }
                });
                assertEquals("format=" + format, siblings, read.size());
                assertEquals(Integer.valueOf(siblings - 1), read.get(siblings - 1));
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void hostileDeepNestingThrowsIORuntimeExceptionWithoutStackOverflow() {
        int hostileDepth = 1000;
        StringBuilder deepJson = new StringBuilder(hostileDepth * 6);
        for (int i = 0; i < hostileDepth; i++)
            deepJson.append("{\"a\":");
        deepJson.append("1");
        for (int i = 0; i < hostileDepth; i++)
            deepJson.append('}');

        for (WireType format : new WireType[]{WireType.TEXT, WireType.YAML_ONLY, WireType.JSON_ONLY}) {
            Bytes<?> bytes = Bytes.from(deepJson.toString());
            try {
                assertThrows("format=" + format,
                        IORuntimeException.class, () -> format.apply(bytes).getValueIn().object());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void systemPropertyConfiguresAndFallsBackOnInvalidValues() {
        System.setProperty(MAX_DEPTH_PROPERTY, "8");
        for (WireType format : FORMATS) {
            Bytes<?> ok = Bytes.allocateElasticOnHeap();
            Bytes<?> tooDeep = Bytes.allocateElasticOnHeap();
            try {
                writeNestedMaps(format.apply(ok), 8);
                Wire readerOk = format.apply(ok);
                assertEquals(8, measureMapDepth(readerOk.getValueIn().object()));

                writeNestedMaps(format.apply(tooDeep), 9);
                Wire readerTooDeep = format.apply(tooDeep);
                assertThrows("format=" + format,
                        IORuntimeException.class, () -> readerTooDeep.getValueIn().object());
            } finally {
                ok.releaseLast();
                tooDeep.releaseLast();
            }
        }

        // Invalid system properties log WARN once per distinct value and fall back to default 128
        Map<ExceptionKey, Integer> recorded = Jvm.recordExceptions();
        try {
            for (String bad : new String[]{"0", "-5", "not-a-number"}) {
                System.setProperty(MAX_DEPTH_PROPERTY, bad);
                Bytes<?> ok128 = Bytes.allocateElasticOnHeap();
                Bytes<?> fail129 = Bytes.allocateElasticOnHeap();
                try {
                    writeNestedMaps(WireType.TEXT.apply(ok128), DEFAULT_MAX_DEPTH);
                    assertEquals(DEFAULT_MAX_DEPTH, measureMapDepth(WireType.TEXT.apply(ok128).getValueIn().object()));

                    writeNestedMaps(WireType.TEXT.apply(fail129), DEFAULT_MAX_DEPTH + 1);
                    assertThrows(IORuntimeException.class, () -> WireType.TEXT.apply(fail129).getValueIn().object());
                } finally {
                    ok128.releaseLast();
                    fail129.releaseLast();
                }
                assertEquals("Expected exactly one WARN for invalid value " + bad,
                        1, countWarnings(recorded, "Invalid value '" + bad + "' for system property " + MAX_DEPTH_PROPERTY));
            }
        } finally {
            Jvm.resetExceptionHandlers();
        }
    }

    private static int countWarnings(Map<ExceptionKey, Integer> recorded, String snippet) {
        int total = 0;
        for (Map.Entry<ExceptionKey, Integer> entry : recorded.entrySet()) {
            String message = entry.getKey().message;
            if (message != null && message.contains(snippet))
                total += entry.getValue();
        }
        return total;
    }

    static final class Node extends SelfDescribingMarshallable {
        int id;
        Node next;

        Node() {
        }

        Node(int id) {
            this.id = id;
        }
    }
}
