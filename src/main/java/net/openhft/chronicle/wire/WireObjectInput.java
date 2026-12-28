/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInput;

/**
 * Adapts a {@link WireIn} source to the {@link ObjectInput} API.
 * Useful when Chronicle Wire data must be consumed via {@code ObjectInput}.
 * Methods delegate to the underlying {@code WireIn} and its {@link ValueIn}.
 * Behaviour may differ from standard Java serialisation depending on the wire format.
 * <p>
 * This class is package-private and used internally.
 */
class WireObjectInput implements ObjectInput {
    private final WireIn wire;
    // the unread rest of the byte-array value last read by read(byte[], int, int), if any
    private Bytes<byte[]> pending;
    // the wire bytes and read position at which pending is still valid
    private Bytes<?> pendingWireBytes;
    private long pendingWirePosition = -1;

    WireObjectInput(WireIn wire) {
        this.wire = wire;
    }

    /**
     * Delegates to {@link ValueIn#object()}.
     */
    @Nullable
    @Override
    public Object readObject() throws ClassNotFoundException, IOException {
        return wire.getValueIn().object();
    }

    /**
     * Returns the next byte kept from a partially read byte-array value, if any; otherwise reads
     * the next wire value and returns its low eight bits, or {@code -1} if no data remain.
     */
    @Override
    public int read() throws IOException {
        if (pendingRemaining() > 0)
            return pending.readUnsignedByte();
        if (wire.bytes().readRemaining() <= 0)
            return -1;
        return readByteValue() & 0xFF;
    }

    private byte readByteValue() {
        ValueIn in = wire.getValueIn();
        return in.wireIn() instanceof RawWire ? in.int8() : (byte) readNarrowNumber(in, Byte.MIN_VALUE, 0xff);
    }

    // A self-describing wire can store either signed or unsigned text or numeric tokens for the same bits.
    private static int readNarrowNumber(ValueIn in, int minimum, int maximum) {
        int value = in.int32();
        if (value < minimum || value > maximum)
            throw new IllegalStateException("Value " + value + " outside " + minimum + ".." + maximum);
        return value;
    }

    @Override
    public int read(@NotNull byte[] b) throws IOException {
        return read(b, 0, b.length);
    }

    /**
     * Reads up to {@code len} bytes into {@code b[off .. off + len)} and returns the number read.
     * <p>
     * If no bytes are kept from an earlier partial read, the next wire value is read as a whole
     * byte array; bytes that do not fit are kept for the next byte read. A read never spans two
     * wire values, so it may return fewer than {@code len} bytes before the end of the data.
     *
     * @return the number of bytes read, zero for an empty request or -1 at end of input
     * @throws IndexOutOfBoundsException if {@code off} or {@code len} is negative or
     *                                   {@code off + len > b.length}
     */
    @Override
    public int read(@NotNull byte[] b, int off, int len) throws IOException {
        checkFromIndexSize(off, len, b.length);
        if (len == 0)
            return 0;
        while (pendingRemaining() <= 0) {
            final Bytes<?> wireBytes = wire.bytes();
            if (wireBytes.readRemaining() <= 0)
                return -1;
            final long position = wireBytes.readPosition();
            if (pending == null)
                pending = Bytes.allocateElasticOnHeap();
            pending.clear();
            wire.getValueIn().bytes(pending);
            if (pending.readRemaining() == 0 && wireBytes.readPosition() == position)
                return -1;
            pendingWireBytes = wireBytes;
            pendingWirePosition = wireBytes.readPosition();
        }
        final int n = (int) Math.min(len, pending.readRemaining());
        pending.read(b, off, n);
        return n;
    }

    /**
     * Returns the number of bytes kept from a partially read byte-array value, after dropping
     * them if the wire has been read or repositioned since.
     */
    private long pendingRemaining() {
        if (pending == null)
            return 0;
        final Bytes<?> wireBytes = wire.bytes();
        if (wireBytes != pendingWireBytes || wireBytes.readPosition() != pendingWirePosition) {
            pending.clear();
            pendingWireBytes = null;
            pendingWirePosition = -1;
            return 0;
        }
        return pending.readRemaining();
    }

    void discardPending() {
        if (pending != null) {
            pending.releaseLast();
            pending = null;
        }
        pendingWireBytes = null;
        pendingWirePosition = -1;
    }

    private static void checkFromIndexSize(int off, int len, int length) {
        if ((off | len) < 0 || len > length - off)
            throw new IndexOutOfBoundsException("off: " + off + ", len: " + len + ", length: " + length);
    }

    /**
     * Skips up to {@code n} bytes. A positive skip consumes the current buffered array
     * before advancing the wire. A negative value may rewind the underlying bytes.
     */
    @Override
    public long skip(long n) throws IOException {
        if (n > 0 && pendingRemaining() > 0) {
            long count = Math.min(n, pending.readRemaining());
            pending.readSkip(count);
            return count;
        }
        @NotNull final Bytes<?> bytes = wire.bytes();
        final long maxRewind = bytes.start() - bytes.readPosition();
        long len = Math.max(maxRewind, Math.min(bytes.readRemaining(), n));
        bytes.readSkip(len);
        return len;
    }

    /**
     * Estimate of readable bytes: those kept from a partial read plus the bytes remaining in the
     * wire, which may include framing.
     */
    @Override
    public int available() throws IOException {
        return (int) Math.min(Integer.MAX_VALUE, pendingRemaining() + wire.bytes().readRemaining());
    }

    /** No-op: lifecycle managed externally. */
    @Override
    public void close() throws IOException {
    }

    /** Fills the array or throws {@link EOFException}. */
    @Override
    public void readFully(byte[] b) throws IOException {
        readFully(b, 0, b.length);
    }

    /**
     * Fills {@code b[off .. off + len)} by repeated {@link #read(byte[], int, int)} calls, which
     * may span several wire values.
     *
     * @throws IndexOutOfBoundsException if {@code off} or {@code len} is negative or
     *                                   {@code off + len > b.length}
     * @throws EOFException              if the data end before {@code len} bytes are read
     */
    @Override
    public void readFully(byte[] b, int off, int len) throws IOException {
        checkFromIndexSize(off, len, b.length);
        while (len > 0) {
            final int n = read(b, off, len);
            if (n <= 0)
                throw new EOFException();
            off += n;
            len -= n;
        }
    }

    /** Unsupported. */
    @Override
    public int skipBytes(int n) throws IOException {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean readBoolean() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        return wire.getValueIn().bool();
    }

    @Override
    public byte readByte() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        return readByteValue();
    }

    @Override
    public int readUnsignedByte() throws IOException {
        return readByte() & 0xFF;
    }

    @Override
    public short readShort() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        ValueIn in = wire.getValueIn();
        return in.wireIn() instanceof RawWire ? in.int16() : (short) readNarrowNumber(in, Short.MIN_VALUE, 0xffff);
    }

    @Override
    public int readUnsignedShort() throws IOException {
        return readShort() & 0xFFFF;
    }

    @Override
    public char readChar() throws IOException {
        return (char) readShort();
    }

    @Override
    public int readInt() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        return wire.getValueIn().int32();
    }

    @Override
    public long readLong() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        return wire.getValueIn().int64();
    }

    @Override
    public float readFloat() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        return wire.getValueIn().float32();
    }

    @Override
    public double readDouble() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        return wire.getValueIn().float64();
    }

    @NotNull
    @Override
    public String readLine() throws IOException {
        return readUTF();
    }

    @NotNull
    @Override
    public String readUTF() throws IOException {
        if (wire.bytes().readRemaining() <= 0)
            throw new EOFException();
        return wire.getValueIn().text();
    }
}
