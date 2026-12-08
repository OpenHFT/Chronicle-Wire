/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.core.Jvm;

final class NumericRangeChecks {
    static final boolean CHECK_NARROW_READ_RANGE = Jvm.getBoolean("wire.checkNarrowReadRange");

    private NumericRangeChecks() {
    }

    static long check(long value, long min, long max, String type) {
        if (CHECK_NARROW_READ_RANGE && (value < min || value > max))
            throw new NarrowReadRangeException("value " + value + " cannot be cast to " + type + " without loss of information");
        return value;
    }

    static IllegalStateException propagate(IllegalStateException e) {
        return e instanceof NarrowReadRangeException ? e : new NarrowReadRangeException(e);
    }

    static final class NarrowReadRangeException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        NarrowReadRangeException(String message) {
            super(message);
        }

        NarrowReadRangeException(IllegalStateException cause) {
            super(cause.getMessage(), cause);
        }
    }
}
