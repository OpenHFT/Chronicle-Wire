/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.BytesIn;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.io.IORuntimeException;

final class FlowSequenceChecks {
    static final boolean REJECT_EMPTY = Jvm.getBoolean("wire.rejectEmptySequenceElements");

    private FlowSequenceChecks() {
    }

    // The parser has identified a comma in a flow sequence. Look ahead without consuming
    // input so the normal parser retains ownership of comments, line numbers and the cursor.
    static void checkAfterComma(BytesIn<?> in, long next) {
        boolean comment = false;
        for (long end = in.readLimit(); next < end; next++) {
            int ch = in.peekUnsignedByte(next);
            if (ch == '\n' || ch == '\r') {
                comment = false;
            } else if (!comment && ch != ' ' && ch != '\t') {
                if (ch == ',')
                    throw new IORuntimeException("Empty flow sequence element at byte " + next);
                if (ch != '#')
                    return;
                comment = true;
            }
        }
    }
}
