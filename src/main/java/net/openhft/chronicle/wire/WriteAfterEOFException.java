/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

/**
 * Thrown by {@link WireOut#enterHeader(long)} when an attempt is made to write at or after an
 * end-of-data (EOF) marker. For {@code enterHeader(long)}, the marker acts as a hard seal: a
 * rolling output catches this at its storage boundary and moves to another context. Note that
 * {@link WireOut#writingDocument(boolean)} and {@link WireOut#writeDocument(boolean, WriteMarshallable)}
 * do not call {@code enterHeader(long)} and do not guard against {@link Wires#END_OF_DATA}.
 */
public class WriteAfterEOFException extends IllegalStateException {
    private static final long serialVersionUID = 0L;

    /**
     * Constructs the exception with its established message, which retains {@code "at EOF"} for
     * compatibility with existing callers and tests.
     */
    public WriteAfterEOFException() {
        super("You should not be able to write at EOF");
    }
}
