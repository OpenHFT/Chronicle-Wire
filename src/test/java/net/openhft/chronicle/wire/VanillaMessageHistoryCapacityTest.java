/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Verifies unsigned count decoding, hop-capacity reservation, and atomic failure
 * (no partial mutation) in {@link VanillaMessageHistory} across binary and structured wires.
 */
public class VanillaMessageHistoryCapacityTest extends WireTestCommon {

    // Enough trailing bytes for readMarshallable to take the direct-memory path
    private static final int DIRECT_PADDING = VanillaMessageHistory.MAX_LENGTH + 64;

    private static final SourceContext SOURCE = new SourceContext() {
        @Override
        public int sourceId() {
            return 42;
        }

        @Override
        public long index() {
            return 43L;
        }
    };

    private static VanillaMessageHistory populated(int sources, int timings) {
        VanillaMessageHistory h = new VanillaMessageHistory();
        h.reset();
        for (int i = 0; i < sources; i++)
            h.addSource(100 + i, 1000L + i);
        for (int i = 0; i < timings; i++)
            h.addTiming(10_000L + i);
        return h;
    }

    private static VanillaMessageHistory sentinelHistory() {
        VanillaMessageHistory h = new VanillaMessageHistory();
        h.reset();
        h.addSource(7, 77L);
        h.addTiming(777L);
        return h;
    }

    private static void assertSentinelUnchanged(VanillaMessageHistory h) {
        assertEquals(1, h.sources());
        assertEquals(7, h.sourceId(0));
        assertEquals(77L, h.sourceIndex(0));
        assertEquals(1, h.timings());
        assertEquals(777L, h.timing(0));
    }

    private static void writeStructured(WireOut wire, int sources, int timings) {
        wire.write("sources").sequence(null, (ignored, out) -> {
            for (int i = 0; i < sources; i++) {
                out.uint32(100 + i);
                out.int64_0x(1000L + i);
            }
        });
        wire.write("timings").sequence(null, (ignored, out) -> {
            for (int i = 0; i < timings; i++) {
                out.int64(10_000L + i);
            }
        });
    }

    private static void writeCraftedBinary(Bytes<?> bytes, int sources, int timings, boolean withWireCode) {
        if (withWireCode)
            bytes.writeUnsignedByte(BinaryWireCode.HISTORY_MESSAGE);
        bytes.writeUnsignedByte(sources);
        for (int i = 0; i < sources; i++)
            bytes.writeInt(i);
        for (int i = 0; i < sources; i++)
            bytes.writeLong(i);
        bytes.writeUnsignedByte(timings);
        for (int i = 0; i < timings; i++)
            bytes.writeLong(i);
    }

    @Test
    public void binaryReads128SourcesAndHighTimingsWithAutoAppendDisabled() {
        int max = VanillaMessageHistory.MESSAGE_HISTORY_LENGTH;
        for (boolean direct : new boolean[]{false, true}) {
            Bytes<?> bytes = direct ? Bytes.allocateElasticDirect(16 << 10) : Bytes.allocateElasticOnHeap();
            try {
                Wire wire = WireType.BINARY.apply(bytes);
                VanillaMessageHistory sent = populated(max, 130);
                sent.useBytesMarshallable(true);
                sent.writeMarshallable((WireOut) wire);
                long end = bytes.writePosition();
                if (direct) {
                    for (int i = 0; i < DIRECT_PADDING; i++)
                        bytes.writeByte((byte) 0);
                }
                wire.parent(SOURCE);

                VanillaMessageHistory received = new VanillaMessageHistory();
                received.addSourceDetails(false);
                received.readMarshallable((WireIn) wire);

                assertEquals(max, received.sources());
                assertEquals(100 + max - 1, received.sourceId(max - 1));
                assertEquals(1000L + max - 1, received.sourceIndex(max - 1));
                assertEquals(131, received.timings());
                assertEquals(end, bytes.readPosition());
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void binaryReservesAutoAppendHopAndFailsBeforePartialMutation() {
        int max = VanillaMessageHistory.MESSAGE_HISTORY_LENGTH;
        for (boolean direct : new boolean[]{false, true}) {
            // 127 sources with auto-append enabled receives 128th hop cleanly
            Bytes<?> bytes127 = direct ? Bytes.allocateElasticDirect(16 << 10) : Bytes.allocateElasticOnHeap();
            try {
                Wire wire = WireType.BINARY.apply(bytes127);
                VanillaMessageHistory sent = populated(max - 1, 2);
                sent.useBytesMarshallable(true);
                sent.writeMarshallable((WireOut) wire);
                long end = bytes127.writePosition();
                if (direct) {
                    for (int i = 0; i < DIRECT_PADDING; i++)
                        bytes127.writeByte((byte) 0);
                }
                wire.parent(SOURCE);

                VanillaMessageHistory received = new VanillaMessageHistory();
                received.addSourceDetails(true);
                received.readMarshallable((WireIn) wire);

                assertEquals(max, received.sources());
                assertEquals(SOURCE.sourceId(), received.sourceId(max - 1));
                assertEquals(SOURCE.index(), received.sourceIndex(max - 1));
                assertEquals(4, received.timings());
                assertEquals(end, bytes127.readPosition());
            } finally {
                bytes127.releaseLast();
            }

            // 128 sources with auto-append enabled throws IllegalStateException before mutating target
            Bytes<?> bytes128 = direct ? Bytes.allocateElasticDirect(16 << 10) : Bytes.allocateElasticOnHeap();
            try {
                Wire wire = WireType.BINARY.apply(bytes128);
                VanillaMessageHistory sent = populated(max, 2);
                sent.useBytesMarshallable(true);
                sent.writeMarshallable((WireOut) wire);
                long end = bytes128.writePosition();
                if (direct) {
                    for (int i = 0; i < DIRECT_PADDING; i++)
                        bytes128.writeByte((byte) 0);
                }
                wire.parent(SOURCE);

                VanillaMessageHistory received = sentinelHistory();
                received.addSourceDetails(true);
                assertThrows(IllegalStateException.class, () -> received.readMarshallable((WireIn) wire));
                assertSentinelUnchanged(received);
                assertEquals(0L, bytes128.readPosition());

                // Disabling auto-append allows reading the full 128-hop record cleanly
                received.addSourceDetails(false);
                received.readMarshallable((WireIn) wire);
                assertEquals(max, received.sources());
                assertEquals(3, received.timings());
                assertEquals(end, bytes128.readPosition());
            } finally {
                bytes128.releaseLast();
            }
        }
    }

    @Test
    public void structuredWiresReserveHopCapacityAndPreventPartialMutation() {
        int maxSources = VanillaMessageHistory.MESSAGE_HISTORY_LENGTH;
        int maxTimings = maxSources * 2;
        for (WireType wireType : new WireType[]{WireType.TEXT, WireType.YAML_ONLY}) {
            // 127 sources + 255 timings with auto-append enabled succeeds cleanly
            Bytes<?> okBytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = wireType.apply(okBytes);
                writeStructured(wire, maxSources - 1, maxTimings - 1);
                wire.parent(SOURCE);

                VanillaMessageHistory received = new VanillaMessageHistory();
                received.addSourceDetails(true);
                received.readMarshallable(wire);

                assertEquals(maxSources, received.sources());
                assertEquals(SOURCE.sourceId(), received.sourceId(maxSources - 1));
                assertEquals(SOURCE.index(), received.sourceIndex(maxSources - 1));
                assertEquals(maxTimings, received.timings());
            } finally {
                okBytes.releaseLast();
            }

            // 128 sources + 256 timings with auto-append disabled succeeds cleanly
            Bytes<?> fullBytes = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = wireType.apply(fullBytes);
                writeStructured(wire, maxSources, maxTimings);
                wire.parent(SOURCE);

                VanillaMessageHistory received = new VanillaMessageHistory();
                received.addSourceDetails(false);
                received.readMarshallable(wire);

                assertEquals(maxSources, received.sources());
                assertEquals(maxTimings, received.timings());
            } finally {
                fullBytes.releaseLast();
            }

            // 128 sources with auto-append enabled fails before mutating receiver
            Bytes<?> overSourcesAuto = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = wireType.apply(overSourcesAuto);
                writeStructured(wire, maxSources, 1);
                wire.parent(SOURCE);

                VanillaMessageHistory received = sentinelHistory();
                received.addSourceDetails(true);
                assertThrows(IllegalStateException.class, () -> received.readMarshallable(wire));
                assertSentinelUnchanged(received);
            } finally {
                overSourcesAuto.releaseLast();
            }

            // 129 sources with auto-append disabled fails before mutating receiver
            Bytes<?> overSourcesRaw = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = wireType.apply(overSourcesRaw);
                writeStructured(wire, maxSources + 1, 1);

                VanillaMessageHistory received = sentinelHistory();
                received.addSourceDetails(false);
                assertThrows(IllegalStateException.class, () -> received.readMarshallable(wire));
                assertSentinelUnchanged(received);
            } finally {
                overSourcesRaw.releaseLast();
            }

            // 256 timings with auto-append enabled fails before mutating receiver (sources also untouched)
            Bytes<?> overTimingsAuto = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = wireType.apply(overTimingsAuto);
                writeStructured(wire, 3, maxTimings);
                wire.parent(SOURCE);

                VanillaMessageHistory received = sentinelHistory();
                received.addSourceDetails(true);
                assertThrows(IllegalStateException.class, () -> received.readMarshallable(wire));
                assertSentinelUnchanged(received);
            } finally {
                overTimingsAuto.releaseLast();
            }

            // 257 timings with auto-append disabled fails before mutating receiver
            Bytes<?> overTimingsRaw = Bytes.allocateElasticOnHeap();
            try {
                Wire wire = wireType.apply(overTimingsRaw);
                writeStructured(wire, 3, maxTimings + 1);

                VanillaMessageHistory received = sentinelHistory();
                received.addSourceDetails(false);
                assertThrows(IllegalStateException.class, () -> received.readMarshallable(wire));
                assertSentinelUnchanged(received);
            } finally {
                overTimingsRaw.releaseLast();
            }
        }
    }

    @Test
    public void binaryRejectsCraftedSourceCountAbove128BeforeMutation() {
        for (boolean direct : new boolean[]{false, true}) {
            Bytes<?> bytes = direct ? Bytes.allocateElasticDirect(16 << 10) : Bytes.allocateElasticOnHeap();
            try {
                writeCraftedBinary(bytes, 129, 0, false);
                if (direct) {
                    for (int i = 0; i < DIRECT_PADDING; i++)
                        bytes.writeByte((byte) 0);
                }
                VanillaMessageHistory received = sentinelHistory();
                received.addSourceDetails(false);
                assertThrows(IllegalStateException.class, () -> received.readMarshallable(bytes));
                assertSentinelUnchanged(received);
            } finally {
                bytes.releaseLast();
            }
        }
    }

    @Test
    public void addSourceAndBinaryWriteEnforceCapacityLimits() {
        VanillaMessageHistory full = populated(VanillaMessageHistory.MESSAGE_HISTORY_LENGTH, 255);
        assertThrows(IllegalStateException.class, () -> full.addSource(999, 999L));
        assertEquals(VanillaMessageHistory.MESSAGE_HISTORY_LENGTH, full.sources());

        for (boolean direct : new boolean[]{false, true}) {
            Bytes<?> bytes = direct ? Bytes.allocateElasticDirect(16 << 10) : Bytes.allocateElasticOnHeap();
            try {
                assertThrows(ArithmeticException.class, () -> full.writeMarshallable(bytes));
            } finally {
                bytes.releaseLast();
            }
        }
    }
}
