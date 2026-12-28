/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.*;
import net.openhft.chronicle.core.io.IORuntimeException;
import net.openhft.chronicle.core.io.InvalidMarshallableException;
import net.openhft.chronicle.core.util.IgnoresEverything;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Text based wire format for Comma Separated Values (CSV).
 *
 * <p>Suitable for simple tabular data where each line represents a record and fields
 * are delimited by commas. The first non-comment line is treated as a header row and defines the
 * column names for subsequent rows. Nested or complex structures are not fully
 * represented and may need to be flattened before writing to CSV.
 *
 * <p>After optional indentation, a hash followed by a space or tab starts a comment line,
 * including before the header. Quote a literal first field with that prefix, for
 * example {@code "# desk",qty} or {@code "# Tokyo",7}. A first field beginning
 * with {@code #Tokyo} needs no quotes for this rule.
 */
public class CSVWire extends TextWire {

    /**
     * Thread local tester used when parsing CSV fields to honour escaping rules
     * for commas within quoted text.
     */
    private static final ThreadLocal<StopCharTester> ESCAPED_END_OF_TEXT = ThreadLocal.withInitial(
            StopCharTesters.COMMA_STOP::escaping);

    /**
     * Field names parsed from the header row. These are used to
     * map subsequent column values when reading records.
     */
    private final List<String> header = new ArrayList<>();

    /**
     * Creates a wire backed by the supplied bytes and parses the first non-comment line as
     * the header row. Empty bytes have no header, so an empty wire can be created
     * (for example by {@link WireType#CSV}) and reports no records.
     *
     * @param bytes   underlying bytes containing CSV text
     * @param use8bit {@code true} to read 8-bit characters, otherwise UTF-8
     */
    @SuppressWarnings("rawtypes")
    public CSVWire(@NotNull Bytes<?> bytes, boolean use8bit) {
        super(bytes, use8bit);
        skipMarkedComments();
        while (lineStart == 0 && bytes.readRemaining() > 0) {
            long start = bytes.readPosition();
            header.add(valueIn.text());
            if (bytes.readPosition() == start)
                break;
        }
    }

    /**
     * Creates a wire from the given bytes using UTF-8 encoding.
     *
     * @param bytes underlying CSV data
     */
    @SuppressWarnings("rawtypes")
    public CSVWire(@NotNull Bytes<?> bytes) {
        this(bytes, false);
    }

    /**
     * Builds a {@code CSVWire} by loading the contents of the given file.
     * Files use 8-bit parsing. Inline strings use the text reader.
     *
     * @param name file name or {@code =} followed by inline Java text
     * @return new instance containing the file content
     * @throws IOException if the file cannot be read
     */
    @NotNull
    public static CSVWire fromFile(String name) throws IOException {
        if (name.startsWith("="))
            return new CSVWire(Wires.bytesForInlineText(name));
        return new CSVWire(BytesUtil.readFile(name), true);
    }

    /**
     * Creates a wire from the supplied text.
     *
     * @param text CSV data in string form
     * @return new instance containing the text
     */
    @NotNull
    public static CSVWire from(@NotNull String text) {
        return new CSVWire(Bytes.from(text));
    }

    /**
     * Returns a thread local tester configured for CSV fields and resets its
     * state before use.
     */
    @NotNull
    static StopCharTester getEscapingCSVEndOfText() {
        StopCharTester escaping = ESCAPED_END_OF_TEXT.get();
        // reset the tester.
        escaping.isStopChar(' ');
        return escaping;
    }

    /**
     * Factory for {@link CSVValueOut} instances used when writing values.
     */
    @NotNull
    @Override
    protected CSVValueOut createValueOut() {
        return new CSVValueOut();
    }

    /**
     * Factory for {@link CSVValueIn} instances used when reading values.
     */
    @NotNull
    @Override
    protected TextValueIn createValueIn() {
        return new CSVValueIn();
    }

    /**
     * Reads the next column value into {@code sb} assuming the wire is
     * positioned at the start of a field.
     */
    @Override
    @NotNull
    public StringBuilder readField(@NotNull StringBuilder sb) {
        valueIn.text(sb);
        return sb;
    }

    private static boolean lineEnding(int ch) {
        return ch == '\r' || ch == '\n';
    }

    private static boolean indentation(int ch) {
        return ch == ' ' || ch == '\t' || ch == '\f' || ch == 11;
    }

    private static boolean markerSpace(int ch) {
        return ch == ' ' || ch == '\t';
    }

    // Look ahead without consuming any data when the next line is a record.
    private boolean consumeComment(@Nullable StringBuilder explicit) {
        long start = bytes.readPosition();
        final long limit = bytes.readLimit();
        long marker = start;
        while (marker < limit) {
            int ch = bytes.readUnsignedByte(marker);
            if (!lineEnding(ch) && !indentation(ch))
                break;
            marker++;
        }
        if (limit - marker < 2 || bytes.readUnsignedByte(marker) != '#'
                || !markerSpace(bytes.readUnsignedByte(marker + 1)))
            return false;
        // A caller can arrive after consuming part of the indentation, or inside a field.
        for (long pos = marker; pos > bytes.start();) {
            int ch = bytes.readUnsignedByte(--pos);
            if (lineEnding(ch))
                break;
            if (!indentation(ch))
                return false;
        }
        long body = marker + 2;
        while (body < limit && markerSpace(bytes.readUnsignedByte(body)))
            body++;
        long end = body;
        while (end < limit && !lineEnding(bytes.readUnsignedByte(end)))
            end++;
        long next = end;
        if (next < limit && bytes.readUnsignedByte(next++) == '\r'
                && next < limit && bytes.readUnsignedByte(next) == '\n')
            next++;
        StringBuilder text = explicit;
        if (text == null && !(commentListener instanceof IgnoresEverything))
            text = new StringBuilder();
        if (text != null) {
            bytes.readPosition(body);
            int length = Math.toIntExact(end - body);
            if (use8bit) {
                for (long pos = body; pos < end; pos++)
                    text.append((char) bytes.readUnsignedByte(pos));
            } else
                AppendableUtil.parseUtf8(bytes, text, true, length);
        }
        bytes.readPosition(next);
        if (text != null && explicit == null)
            commentListener.accept(text);
        return true;
    }

    private void skipMarkedComments() {
        while (consumeComment(null)) {
            // Consume consecutive comment lines before returning to the record reader.
        }
    }

    @Override
    public boolean isNotEmptyAfterPadding() {
        long pos = bytes.readPosition();
        if (pos > bytes.start() && bytes.peekUnsignedByte() == '\n' && bytes.readUnsignedByte(pos - 1) == '\r')
            bytes.readSkip(1);
        do {
            skipMarkedComments();
        } while (skipBlankLine());
        return super.isNotEmptyAfterPadding();
    }

    /**
     * Skips one blank line, but only from the start of a line. A line ending after a comma or a value ends that
     * record, so it is not consumed here.
     */
    private boolean skipBlankLine() {
        final long start = bytes.start();
        final long limit = bytes.readLimit();
        long pos = bytes.readPosition();
        while (pos > start && indentation(bytes.readUnsignedByte(pos - 1)))
            pos--;
        if (pos > start && !lineEnding(bytes.readUnsignedByte(pos - 1)))
            return false;
        for (pos = bytes.readPosition(); pos < limit; pos++) {
            int ch = bytes.readUnsignedByte(pos);
            if (lineEnding(ch)) {
                bytes.readPosition(pos + 1);
                lineStart = pos + 1;
                return true;
            }
            if (!indentation(ch))
                return false;
        }
        return false;
    }
    /** Consumes leading whitespace and marked comment lines before a record. */
    public void consumePaddingStart() {
        for (;;) {
            skipMarkedComments();
            int ch = peekCode();
            if (!Character.isWhitespace(ch))
                return;
            bytes.readSkip(1);
            if (ch == '\n' || ch == '\r')
                lineStart = bytes.readPosition();
        }
    }

    /**
     * Skips whitespace at the current position. Newlines and commas are not
     * consumed here.
     */
    @Override
    public void consumePadding() {
        for (; ; ) {
            int codePoint = peekCode();
            if (Character.isWhitespace(codePoint) && codePoint >= ' ') {
                bytes.readSkip(1);
            } else {
                break;
            }
        }
    }

    /**
     * Skips whitespace after a value and, when {@code commas > 0}, the field separator
     * that follows it.
     * <p>
     * A value parser usually consumes the comma that ends an unquoted field. A number
     * or quoted text parser can stop on a closing quote or a space ({@code "1",2} or {@code 1 ,2}),
     * leaving the comma unread. In that case the comma is skipped here so the next
     * column is not read as empty. If the byte just consumed was already a comma, or a
     * line ending, no further comma is skipped, so empty columns such as {@code 1,,3}
     * are preserved. Line endings are never consumed.
     *
     * @param commas the maximum number of separators to skip; at most one is skipped
     */
    @Override
    public void consumePadding(int commas) {
        final long pos = bytes.readPosition();
        final int prev = pos > bytes.start() ? bytes.readUnsignedByte(pos - 1) : -1;
        consumePadding();
        if (commas > 0 && prev != ',' && prev != '\n' && prev != '\r' && prev != -1
                && peekCode() == ',') {
            bytes.readSkip(1);
            consumePadding();
        }
    }

    /**
     * After a quoted field, consumes either the following comma separator (with
     * surrounding whitespace) or a single trailing line ending (CR, LF, or CRLF),
     * updating {@link #lineStart} when a line ending is consumed. Returns
     * {@code true} when a line ending was consumed.
     */
    private boolean finishQuotedField() {
        final long pos = bytes.readPosition();
        final int prev = pos > bytes.start() ? bytes.readUnsignedByte(pos - 1) : -1;
        consumePadding();
        if (prev != ',' && prev != '\n' && prev != '\r' && prev != -1) {
            int next = peekCode();
            if (next == ',') {
                bytes.readSkip(1);
                consumePadding();
                return false;
            }
            if (next == '\r' || next == '\n') {
                bytes.readSkip(1);
                if (next == '\r' && peekCode() == '\n')
                    bytes.readSkip(1);
                lineStart = bytes.readPosition();
                return true;
            }
        }
        return false;
    }

    /**
     * Keys are not used when reading CSV so this simply returns {@link #valueIn}.
     */
    @NotNull
    @Override
    public ValueIn read(@NotNull WireKey key) {
        return valueIn;
    }

    /**
     * Reads the next header name into {@code name} and returns the
     * corresponding {@link ValueIn} for the value.
     */
    @NotNull
    @Override
    public ValueIn read(@NotNull StringBuilder name) {
        consumePadding();
        readField(name);
        return valueIn;
    }

    /**
     * Reads one comment line into {@code s}, or clears it and preserves the cursor at a data row.
     */
    @NotNull
    @Override
    public Wire readComment(@NotNull StringBuilder s) {
        s.setLength(0);
        consumeComment(s);
        return this;
    }

    /**
     * Represents the value output functionality specific to the CSV format.
     * It extends the YamlValueOut class to handle specific behaviors associated with
     * writing values in CSV. This includes certain restrictions, such as not supporting
     * type literals and serializable objects in CSV format.
     */
    class CSVValueOut extends YamlValueOut {
        /**
         * CSV has no concept of type literals.
         *
         * @throws UnsupportedOperationException always
         */
        @NotNull
        @Override
        public CSVWire typeLiteral(@Nullable CharSequence type) {
            if (type == null)
                return (CSVWire) nu11();
            throw new UnsupportedOperationException("Type literals not supported in CSV, cannot write " + type);
        }

        /**
         * Writing arbitrary serializable objects is not supported in CSV.
         *
         * @throws UnsupportedOperationException always
         */
        @NotNull
        @Override
        public CSVWire marshallable(@NotNull Serializable object) {
            throw new UnsupportedOperationException("Serializable objects not supported in CSV, cannot write " + object);
        }
    }

    /**
     * Represents the value input functionality specific to the CSV format.
     * It extends the TextValueIn class to handle specific behaviors associated with
     * reading values from CSV. This includes handling CSV specific escape sequences and delimiters.
     */
    class CSVValueIn extends TextValueIn {

        /**
         * Determines whether more data are available after skipping leading
         * padding and comments.
         */
        @Override
        public boolean hasNext() {
            consumePaddingStart();
            return bytes.readRemaining() > 0;
        }

        /**
         * Reads a CSV field into {@code a}, handling quoted values and escaping.
         */
        @Override
        @Nullable <T extends Appendable & CharSequence> T textTo0(@NotNull T a) {
            consumePadding();
            int ch = peekCode();

            switch (ch) {
                case '"': {
                    readQuotedText(a, getEscapingQuotes(), ch);
                    if (finishQuotedField())
                        return a;
                    break;

                }
                case '\'': {
                    readQuotedText(a, getEscapingSingleQuotes(), ch);
                    if (finishQuotedField())
                        return a;
                    break;

                }
                default: {
                    if (bytes.readRemaining() > 0) {
                        if (a instanceof Bytes || use8bit)
                            bytes.parse8bit(a, getEscapingCSVEndOfText());
                        else
                            bytes.parseUtf8(a, getEscapingCSVEndOfText());

                    } else {
                        AppendableUtil.setLength(a, 0);
                    }
                    // trim trailing spaces.
                    while (a.length() > 0)
                        if (Character.isWhitespace(a.charAt(a.length() - 1)))
                            AppendableUtil.setLength(a, a.length() - 1);
                        else
                            break;
                    break;
                }
            }

            // Records any line ending just consumed. No other end character terminates a CSV field.
            peekBack();
            return a;
        }

        /**
         * Reads the text after an opening {@code quote}, leaving the cursor after the closing quote.
         * A doubled quote is one literal quote, as in RFC 4180. Backslash escapes, which this wire
         * writes, are also decoded.
         */
        private <T extends Appendable & CharSequence> void readQuotedText(
                @NotNull T a, @NotNull StopCharTester endOfText, int quote) {
            bytes.readSkip(1);
            parseQuotedText(a, endOfText);
            StringBuilder part = null;
            while (bytes.readUnsignedByte(bytes.readPosition() - 1) == quote && peekCode() == quote) {
                bytes.readSkip(1);
                if (part == null)
                    part = new StringBuilder();
                parseQuotedText(part, endOfText);
                try {
                    a.append((char) quote);
                    for (int i = 0; i < part.length(); i++)
                        a.append(part.charAt(i));
                } catch (IOException e) {
                    throw new IORuntimeException(e);
                }
            }
        }

        private <T extends Appendable & CharSequence> void parseQuotedText(
                @NotNull T a, @NotNull StopCharTester endOfText) {
            if (bytes.readRemaining() == 0) {
                AppendableUtil.setLength(a, 0);
                return;
            }
            if (use8bit)
                bytes.parse8bit(a, endOfText);
            else
                bytes.parseUtf8(a, endOfText);
            unescape(a);
        }

        /**
         * Calculates the remaining characters for the current record by scanning
         * until the next line ending outside a double-quoted field.
         */
        @Override
        protected long readLengthMarshallable() {
            long start = bytes.readPosition();
            try {
                consumePadding();
                boolean startOfField = true;
                for (; ; ) {
                    int code = readCode();
                    if (startOfField && code == '"')
                        skipQuotedText();
                    startOfField = code == ',' || (startOfField && code == ' ');
                    switch (code) {
                        case '\r':
                        case '\n':
                        case 0:
                            return bytes.readPosition() - start - 1;
                        case -1:
                            // readCode() reports EOF without advancing the cursor.
                            return bytes.readPosition() - start;
                        default:
                            // Continue scanning until an end-of-line marker is found
                            break;
                    }
                }
            } finally {
                bytes.readPosition(start);
            }
        }

        /**
         * Moves past the closing double quote of a field, or does not move if the quote is never closed.
         */
        private void skipQuotedText() {
            final long limit = bytes.readLimit();
            for (long pos = bytes.readPosition(); pos < limit; pos++) {
                int ch = bytes.readUnsignedByte(pos);
                if (ch == '\\') {
                    pos++;
                } else if (ch == '"') {
                    if (pos + 1 < limit && bytes.readUnsignedByte(pos + 1) == '"') {
                        pos++;
                    } else {
                        bytes.readPosition(pos + 1);
                        return;
                    }
                }
            }
        }

        /**
         * Returns {@code true} if another field is present on the current line and
         * consumes a trailing comma.
         */
        @Override
        public boolean hasNextSequenceItem() {
            consumePadding();
            int ch = peekCode();
            if (ch == ',') {
                bytes.readSkip(1);
                return true;
            }
            return ch > 0 && ch != ']';
        }

        /**
         * Reads a marshallable object from the current record.
         */
        @Override
        public boolean marshallable(@NotNull ReadMarshallable object) throws InvalidMarshallableException {
            if (isNull())
                return false;
            pushState();
            final long len = readLengthMarshallable();

            final long limit = bytes.readLimit();
            final long position = bytes.readPosition();

            final long newLimit = position + len;
            try {
                // ensure that you can read past the end of this marshable object

                bytes.readLimit(newLimit);
                consumePadding();
                object.readMarshallable(CSVWire.this);
            } finally {
                bytes.readLimit(limit);
                bytes.readPosition(newLimit);
                popState();
            }

            consumePadding();
            return true;
        }
    }
}
