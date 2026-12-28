/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.CommonMarshallable;
import net.openhft.chronicle.core.pool.ClassAliasPool;
import net.openhft.chronicle.core.pool.ClassLookup;
import net.openhft.chronicle.core.values.BooleanValue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Represents a wire type that can be either {@code TextWire} or {@code BinaryWire}
 * (with or without field names).
 * The specific wire type is determined dynamically from the first few readable bytes,
 * see {@link ReadAnyWireAcquisition#acquireWire()}.
 * This class provides flexibility in reading from wires that could be in either format.
 */
public class ReadAnyWire extends AbstractAnyWire implements Wire {

    /**
     * Constructs a new instance of {@code ReadAnyWire} with the provided bytes.
     * The specific wire type will be determined based on these bytes.
     *
     * @param bytes The bytes from which to determine the wire type.
     */
    public ReadAnyWire(@NotNull Bytes<?> bytes) {
        super(bytes, new ReadAnyWireAcquisition(bytes));
    }

    @Override
    public boolean isBinary() {
        return false; // as we don't know
    }

    @Override
    public void classLookup(ClassLookup classLookup) {
        this.wireAcquisition.classLookup(classLookup);
    }

    @Override
    public ClassLookup classLookup() {
        return wireAcquisition.classLookup();
    }

    /**
     * Sets the limit for this reader and for the wire it selects, whether or not the format
     * has been detected yet.
     */
    @NotNull
    @Override
    public ReadAnyWire maxDepth(int maxDepth) {
        super.maxDepth(maxDepth);
        ((ReadAnyWireAcquisition) wireAcquisition).maxDepth(maxDepth);
        return this;
    }

    @Override
    public void clear() {
        bytes.clear();
    }

    @Override
    public void reset() {
        clear();
    }

    @Override
    public int contextCount() {
        return MarshallableOut.UNSET_CONTEXT;
    }

    @NotNull
    @Override
    public BooleanValue newBooleanReference() {
        throw new UnsupportedOperationException("todo");
    }

    @Override
    public boolean useSelfDescribingMessage(@NotNull CommonMarshallable object) {
        return object.usesSelfDescribingMessage();
    }

    @NotNull
    @Override
    public Bytes<?> bytes() {
        return bytes;
    }

    /** Returns the selected wire, or null while an empty input has no detected format. */
    @Nullable
    @Override
    public Wire underlyingWire() {
        ReadAnyWireAcquisition acquisition = (ReadAnyWireAcquisition) wireAcquisition;
        return acquisition.wire == null && bytes.readRemaining() == 0 ? null : acquisition.acquireWire();
    }

    @Override
    public DocumentContext readingDocument() {
        return ((ReadAnyWireAcquisition) wireAcquisition).openDocument(bytes.readPosition(), false);
    }

    @Override
    public DocumentContext readingDocument(long location) {
        return ((ReadAnyWireAcquisition) wireAcquisition).openDocument(location, true);
    }

    /**
     * Represents a mechanism to acquire the correct wire type based on provided bytes.
     * This class is responsible for dynamically determining whether the bytes
     * correspond to a {@code TextWire} or a {@code BinaryWire}.
     */
    static class ReadAnyWireAcquisition implements WireAcquisition {
        /**
         * Maximum number of bytes inspected to detect the wire format.
         */
        static final int SNIFF_LENGTH = 8;
        private final Bytes<?> bytes;
        WireType wireType;
        @Nullable
        Wire wire = null;
        private ClassLookup classLookup = ClassAliasPool.CLASS_ALIASES;
        // zero until set, so that the selected wire keeps its own default
        private int maxDepth;

        /**
         * Constructs a new instance of {@code ReadAnyWireAcquisition} with the provided bytes.
         *
         * @param bytes The bytes used to determine and acquire the appropriate wire type.
         */
        public ReadAnyWireAcquisition(Bytes<?> bytes) {
            this.bytes = bytes;
        }

        @Override
        public void classLookup(ClassLookup classLookup) {
            this.classLookup = classLookup;
            if (wire != null)
                wire.classLookup(classLookup);
        }

        @Override
        public ClassLookup classLookup() {
            return classLookup;
        }

        void maxDepth(int maxDepth) {
            this.maxDepth = maxDepth;
            if (wire != null)
                wire.maxDepth(maxDepth);
        }

        @NotNull
        @Override
        public Supplier<WireType> underlyingType() {
            return () -> wireType;
        }

        /**
         * Returns the wire for the detected format, detecting it on the first call.
         * <p>
         * Detection looks at up to {@value #SNIFF_LENGTH} bytes from the read position, skipping a
         * complete document header if one is present. The input is {@link WireType#TEXT} when those
         * bytes are ASCII or valid UTF-8 (a multi-byte sequence cut off by the end of the window is
         * accepted). Otherwise the first byte with its high bit set decides: a {@link BinaryWireCode}
         * field code means {@link WireType#BINARY}, any other code means
         * {@link WireType#FIELDLESS_BINARY}. Messages shorter than the window are sniffed from the
         * bytes available. The detected type is cached for the life of this acquisition.
         *
         * @return the wire for the detected format, never {@code null}
         * @throws IllegalStateException if there are no readable bytes to detect the format from
         */
        @Override
        @NotNull
        public Wire acquireWire() {
            if (wire != null)
                return wire;
            wireType = detectType(bytes.readPosition());
            return wire = newWire(wireType);
        }

        private DocumentContext openDocument(long position, boolean absolute) {
            if (wire != null)
                return absolute ? wire.readingDocument(position) : wire.readingDocument();
            if (position == bytes.readLimit())
                return NoDocumentContext.INSTANCE;
            WireType type = detectType(position);
            Wire tentative = newWire(type);
            DocumentContext document = absolute ? firstDocumentAt(tentative, position) : tentative.readingDocument();
            if (document.isPresent()) {
                wire = tentative;
                wireType = type;
            }
            return document;
        }

        private DocumentContext firstDocumentAt(Wire tentative, long position) {
            // A provisional binary reader's absolute read widens the limit to capacity.
            // Poll only the bytes visible to the caller until the document type is known.
            long originalPosition = bytes.readPosition();
            long originalLimit = bytes.readLimit();
            bytes.readPosition(position);
            try {
                ReadDocumentContext document = (ReadDocumentContext) tentative.readingDocument();
                document.closeReadLimit(originalLimit);
                document.closeReadPosition(originalPosition);
                return document;
            } catch (RuntimeException | Error failure) {
                bytes.readLimit(originalLimit);
                bytes.readPosition(originalPosition);
                throw failure;
            }
        }

        private Wire newWire(WireType type) {
            Wire selected = type.apply(bytes);
            selected.classLookup(classLookup);
            if (maxDepth > 0)
                selected.maxDepth(maxDepth);
            return selected;
        }

        private WireType detectType(long pos) {
            if (pos < bytes.start() || pos > bytes.readLimit())
                throw new java.nio.BufferUnderflowException();
            final long remaining = bytes.readLimit() - pos;
            if (remaining <= 0)
                throw new IllegalStateException("READ_ANY needs at least 1 readable byte to detect the wire format");

            long start = pos;
            if (remaining > 4) {
                // skip a complete document header so the payload is sniffed, not its length
                final int length = bytes.readInt(pos) & Wires.LENGTH_MASK;
                if (length > 0 && length <= remaining - 4)
                    start = pos + 4;
            }
            final int count = (int) Math.min(SNIFF_LENGTH, pos + remaining - start);
            return detect(bytes, start, count);
        }

        /**
         * Chooses the wire type for {@code count} bytes starting at {@code start}.
         */
        static WireType detect(Bytes<?> bytes, long start, int count) {
            int firstHighBit = -1;
            int continuations = 0;
            boolean utf8 = true;
            for (int i = 0; i < count; i++) {
                final int b = bytes.readUnsignedByte(start + i);
                if (b < 0x80) {
                    if (continuations > 0)
                        utf8 = false;
                    continuations = 0;
                    continue;
                }
                if (firstHighBit < 0)
                    firstHighBit = b;
                if (continuations > 0) {
                    if ((b & 0xC0) == 0x80)
                        continuations--;
                    else
                        utf8 = false;
                } else if (b >= 0xC2 && b <= 0xDF) {
                    continuations = 1;
                } else if (b >= 0xE0 && b <= 0xEF) {
                    continuations = 2;
                } else if (b >= 0xF0 && b <= 0xF4) {
                    continuations = 3;
                } else {
                    utf8 = false;
                }
            }
            if (firstHighBit < 0 || utf8)
                return WireType.TEXT;
            return BinaryWireCode.isFieldCode(firstHighBit)
                    || firstHighBit == BinaryWireCode.EVENT_NAME || firstHighBit == BinaryWireCode.EVENT_OBJECT
                    ? WireType.BINARY
                    : WireType.FIELDLESS_BINARY;
        }

        public Bytes<?> bytes() {
            return bytes;
        }
    }
}
