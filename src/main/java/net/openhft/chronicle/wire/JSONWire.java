/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.*;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.io.ClosedIllegalStateException;
import net.openhft.chronicle.core.io.IORuntimeException;
import net.openhft.chronicle.core.io.InvalidMarshallableException;
import net.openhft.chronicle.core.pool.ClassLookup;
import net.openhft.chronicle.core.scoped.ScopedResource;
import net.openhft.chronicle.core.threads.ThreadLocalHelper;
import net.openhft.chronicle.core.util.ClassNotFoundRuntimeException;
import net.openhft.chronicle.core.util.UnresolvedType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Type;
import java.nio.BufferUnderflowException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Base64;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import static net.openhft.chronicle.bytes.NativeBytes.nativeBytes;

/**
 * Represents the JSON wire format for text-based marshalling and parsing.
 * <p>
 * This class provides functionality for managing JSON data in a wire format.
 * It currently provides a subset of functionalities similar to the YAML wire format.
 * The core capability of this class is to handle JSON data structures as {@code Bytes}
 * objects, allowing for efficient manipulation and parsing.
 */
@SuppressWarnings("this-escape")
public class JSONWire extends TextWire {

    // The rest of null
    private static final @NotNull Bytes<byte[]> _ULL = Bytes.from("ull");
    /**
     * Constant bytes for JSON literal {@code null} suffix.
     */
    @Deprecated(/* to be removed in 2027.x */)
    public static final @NotNull Bytes<byte[]> ULL = _ULL;
    // the rest of true
    private static final @NotNull Bytes<byte[]> _RUE = Bytes.from("rue");
    // the rest of false
    private static final @NotNull Bytes<byte[]> _ALSE = Bytes.from("alse");

    // Bytes for comma, commonly used as JSON separator.
    static final BytesStore<?, ?> COMMA = BytesStore.from(",");

    // A thread-local variable to store a reference to the stop characters tester for JSON parsing.
    static final ThreadLocal<WeakReference<StopCharsTester>> STRICT_ESCAPED_END_OF_TEXT_JSON = new ThreadLocal<>();

    // Supplier for stop character tester for strict JSON text that escapes specific characters.
    static final Supplier<StopCharsTester> STRICT_END_OF_TEXT_JSON_ESCAPING = TextStopCharsTesters.STRICT_END_OF_TEXT_JSON::escaping;

    // Flag to determine whether to use types or not during parsing.
    boolean useTypes;
    // Flag to determine whether to serialize enums in lowercase.
    boolean useLowerCaseEnums;
    private JSONValueOutFromStart valueOutFromStart;
    // Flag to indicate JSONL mode is active
    private boolean jsonlMode;

    // Early-access fix (CORE-132): enabled by -Dchronicle.ea=true unless -Dwire.json.tagBinary=false.
    private boolean tagBinary = Jvm.getBoolean("wire.json.tagBinary", Jvm.getBoolean("chronicle.ea"));

    /**
     * Controls the explicit JSON wrapper for byte values on this wire.
     * When enabled, every non-null {@code Bytes}, {@code BytesStore} and {@code byte[]} value
     * written with {@code bytes(value)} or {@code object(value)}, or as a DTO field, is emitted
     * with the {@code @!binary} wrapper. This includes ASCII {@code BytesStore} values.
     * <p>
     * Values written with {@code text()} remain plain JSON strings. Generated method writers use
     * {@code text()} for arguments declared as {@code Bytes}, {@code BytesStore} or another
     * {@code CharSequence} type, so those arguments are not wrapped.
     * <p>
     * The initial setting comes from {@code wire.json.tagBinary}, falling back to
     * {@code chronicle.ea} (Early Access); both default to {@code false} for backwards compatibility.
     * Enable it only when all readers of the resulting records understand the {@code @!binary} wrapper.
     *
     * @param enabled whether to emit byte values with the explicit {@code @!binary} wrapper
     * @return this wire
     */
    public JSONWire tagBinary(boolean enabled) {
        tagBinary = enabled;
        return this;
    }

    private boolean literalSupplementaryUtf8 = Jvm.getBoolean("wire.json.literalSupplementaryUtf8", Jvm.getBoolean("chronicle.ea"));

    /**
     * Controls whether valid UTF-16 supplementary surrogate pairs are emitted literally as 4-byte
     * RFC 8259 UTF-8 ({@code true}) or as ASCII <code>&#92;uXXXX&#92;uXXXX</code> surrogate escapes ({@code false}).
     * <p>
     * The initial value comes from {@code wire.json.literalSupplementaryUtf8} and defaults to
     * {@code false} so rolling upgrades remain readable by legacy {@code JSONWire} 2026.11 readers
     * while emitting valid RFC 8259 JSON instead of 6-byte CESU-8. Readers always decode literal
     * 4-byte UTF-8, <code>&#92;uXXXX&#92;uXXXX</code> escapes, and legacy CESU-8 regardless of this flag.
     *
     * @param enabled whether to emit supplementary code points as literal 4-byte UTF-8
     * @return this wire
     */
    public JSONWire literalSupplementaryUtf8(boolean enabled) {
        literalSupplementaryUtf8 = enabled;
        return this;
    }

    /**
     * Default constructor, initializes with elastic bytes allocated on heap.
     */
    public JSONWire() {
        this(Bytes.allocateElasticOnHeap());
    }

    /**
     * Constructs a JSONWire with the given bytes and a flag for using 8-bit.
     *
     * @param bytes   The bytes to be used for initializing.
     * @param use8bit Flag indicating whether to use 8-bit representation.
     */
    public JSONWire(@NotNull Bytes<?> bytes, boolean use8bit) {
        super(bytes, use8bit);
        trimFirstCurly(false);
    }

    /**
     * Constructs a JSONWire with the given bytes.
     *
     * @param bytes The bytes to be used for initializing.
     */
    public JSONWire(@NotNull Bytes<?> bytes) {
        this(bytes, false);
    }

    /**
     * Static method to construct a JSONWire from a string representation of JSON.
     *
     * @param text The string containing JSON data.
     * @return A new instance of JSONWire.
     */
    @NotNull
    public static JSONWire from(@NotNull String text) {
        return new JSONWire(Bytes.from(text));
    }

    /**
     * Converts the content of the provided wire to a JSON string.
     *
     * @param wire The wire instance to be converted.
     * @return The string representation of the JSON content.
     * @throws InvalidMarshallableException If there's an error during conversion.
     */
    public static String asText(@NotNull Wire wire) throws InvalidMarshallableException {
        long pos = wire.bytes().readPosition();
        @NotNull JSONWire tw = new JSONWire(nativeBytes());
        wire.copyTo(tw);
        wire.bytes().readPosition(pos);

        return tw.toString();
    }

    /**
     * Determines if a given class is a wrapper type in Java.
     * <p>
     * This is useful for handling certain JSON conversion scenarios where
     * native types have wrapper counterparts, such as int and Integer.
     *
     * @param type The class to be checked.
     * @return {@code true} if the class is a Java wrapper type, otherwise {@code false}.
     */
    static boolean isWrapper(Class<?> type) {
        return type == Integer.class || type == Long.class || type == Float.class ||
                type == Double.class || type == Short.class || type == Character.class ||
                type == Byte.class || type == Boolean.class || type == Void.class;
    }

    @Override
    protected Class<?> defaultKeyClass() {
        return String.class;
    }

    /**
     * Sets the flag to determine whether to use types during the JSON parsing or not.
     * <p>
     * This method is designed to follow the builder pattern, allowing it to be chained with other method calls on the {@code JSONWire} object.
     *
     * @param outputTypes A boolean value indicating whether to use types.
     * @return The current instance of the {@code JSONWire} class.
     */
    public JSONWire useTypes(boolean outputTypes) {
        this.useTypes = outputTypes;
        return this;
    }

    /**
     * Gets the current setting for the use of types during JSON parsing.
     *
     * @return {@code true} if types are being used in the current instance, otherwise {@code false}.
     */
    public boolean useTypes() {
        return useTypes;
    }

    /**
     * Sets the flag to determine whether to serialize enums in lowercase.
     * When enabled, enum values like {@code ACTIVE} will be written as {@code "active"}.
     *
     * @param useLowerCaseEnums A boolean value indicating whether to use lowercase enums.
     * @return The current instance of the {@code JSONWire} class.
     */
    public JSONWire useLowerCaseEnums(boolean useLowerCaseEnums) {
        this.useLowerCaseEnums = useLowerCaseEnums;
        return this;
    }

    /**
     * Gets the current setting for lowercase enum serialization.
     *
     * @return {@code true} if enums are serialized in lowercase, otherwise {@code false}.
     */
    public boolean useLowerCaseEnums() {
        return useLowerCaseEnums;
    }

    @Override
    public @NotNull TextWire useTextDocuments() {
        readContext = new JSONReadDocumentContext(this);
        writeContext = trimFirstCurly()
                ? new TextWriteDocumentContext(this)
                : new JSONWriteDocumentContext(this);
        return this;
    }

    @NotNull
    @Override
    protected JSONValueOut createValueOut() {
        return new JSONValueOut();
    }

    @NotNull
    @Override
    protected TextValueIn createValueIn() {
        return new JSONValueIn() {

            @Override
            public double float64() {
                consumePadding();
                valueIn.skipType();

                if (isNull())
                    return Double.NaN;

                return super.float64();
            }

            @Override
            public void checkRewind() {
                int ch = peekBack();
                if (ch == ':' || ch == '}' || ch == ']')
                    bytes.readSkip(-1);

                // !='l' to handle 'null' in JSON wire
                else if (ch != 'l' && (ch > 'F' && (ch < 'a' || ch > 'f'))) {
                    throw new IllegalArgumentException("Unexpected character in number '" + (char) ch + '\'');
                }
            }
        };
    }

    @Override
    public void copyTo(@NotNull WireOut wire) throws InvalidMarshallableException {
        if (wire.getClass() == getClass()) {
            final Bytes<?> bytes0 = bytes();
            final long length = bytes0.readRemaining();
            wire.bytes().write(this.bytes, bytes0.readPosition(), length);
            this.bytes.readSkip(length);
            return;
        }

        consumePadding();
        trimCurlyBrackets();
        while (bytes.readRemaining() > 1) {
            copyOne(wire, true, true);
            consumePadding();
        }
    }

    private void trimCurlyBrackets() {
        // If the next byte is a closing curly bracket
        if (peekNextByte() == '}') {
            // Move past the closing curly bracket
            bytes.readSkip(1);

            // Consume any padding characters (e.g., whitespace)
            consumePadding();

            // Loop backwards through the byte buffer, trimming whitespace or other padding characters
            while (peekPreviousByte() <= ' ')
                bytes.writeSkip(-1);

            // If the previous character is also a closing curly bracket, skip past it
            if (peekPreviousByte() == '}')
                bytes.writeSkip(-1);

            // TODO: Handle the case where an expected '}' character is missing (potential error situation)
        }
    }

    /**
     * Peeks the previous byte from the current read position without moving the read pointer.
     *
     * @return The byte value just before the current read position.
     */
    private int peekPreviousByte() {
        // Return the byte just before the current read limit
        return bytes.peekUnsignedByte(bytes.readLimit() - 1);
    }

    /**
     * Copies one segment of data from this wire to the given wire output.
     * The segment copied depends on the first character encountered (e.g., '{' indicates a map).
     * This method understands JSON structural elements and translates them appropriately.
     *
     * @param destWire  destination wire to copy the data to.
     * @param expectKeyValues Flag indicating if the current position is inside a map structure.
     * @param topLevel Flag indicating if this is the topmost level of the copy operation.
     * @throws InvalidMarshallableException if there's a problem with copying the data.
     */
    public void copyOne(@NotNull WireOut destWire, boolean expectKeyValues, boolean topLevel) throws InvalidMarshallableException {
        consumePadding();
        int ch = bytes.readUnsignedByte();
        switch (ch) {
            case '\'':
            case '"':
                // Handle quoted values
                copyQuote(destWire, ch, expectKeyValues, topLevel);
                if (expectKeyValues) {
                    // For key-value pairs, consume any padding and expect a colon (:) separator
                    consumePadding();
                    int ch2 = bytes.readUnsignedByte();
                    if (ch2 != ':')
                        throw new IORuntimeException("Expected a ':' but got a '" + (char) ch);

                    // Recursively copy the associated value after the colon
                    copyOne(destWire, false, false);
                }
                return;

            case '{':
                // Determine if this is a type prefix or a standard map, and copy accordingly
                if (isTypePrefix())
                    copyTypePrefix(destWire);
                else
                    copyMap(destWire);
                return;

            case '[':
                // Handle sequences or arrays
                copySequence(destWire);
                return;

            case '+':
            case '-':
            case '0':
            case '1':
            case '2':
            case '3':
            case '4':
            case '5':
            case '6':
            case '7':
            case '8':
            case '9':
            case '.':
                // Handle numeric values
                copyNumber(destWire);
                return;

            case 'N':
            case 'n':
                // Special handling for the 'null' value
                if (compareRest(bytes, _ULL)) {
                    destWire.getValueOut().nu11();
                    return;
                }
                break;

            case 'f':
            case 'F':
                // Special handling for the 'false' value
                if (compareRest(bytes, _ALSE)) {
                    destWire.getValueOut().bool(false);
                    return;
                }
                break;

            case 't':
            case 'T':
                // Special handling for the 'true' value
                if (compareRest(bytes, _RUE)) {
                    destWire.getValueOut().bool(true);
                    return;
                }
                break;

            default:
                break;
        }

        // If the code reaches here, an unexpected character sequence was found
        bytes.readSkip(-1);
        throw new IORuntimeException("Unexpected chars '" + bytes.parse8bit(StopCharTesters.CONTROL_STOP) + "'");
    }

    /**
     * Compares the remaining characters in {@code source} with {@code expected}, consuming
     * them if they match and ensuring the next char is not alphanumeric.
     */
    static boolean compareRest(@NotNull StreamingDataInput<?> source, @NotNull Bytes<?> expected)
            throws BufferUnderflowException, ClosedIllegalStateException {
        if (expected.length() > source.readRemaining())
            return false;
        long position = source.readPosition();
        for (int i = 0; i < expected.length(); i++) {
            if (source.readUnsignedByte() != expected.charAt(i)) {
                source.readPosition(position);
                return false;
            }
        }
        int ch = source.peekUnsignedByte();
        if (Character.isLetterOrDigit(ch)) {
            source.readPosition(position);
            return false;
        }
        while (ch > 0 && ch <= ' ') {
            source.readSkip(1);
            ch = source.peekUnsignedByte();
        }

        return true;
    }

    /**
     * Copies a type prefix from the input to the given wire output.
     * The type prefix is assumed to be a text value prefixed with '@'. This method will extract
     * the type prefix and pass it on to the wire output.
     *
     * @param destWire The wire output to copy the type prefix to.
     * @throws InvalidMarshallableException if there's a problem with copying the data.
     */
    private void copyTypePrefix(WireOut destWire) throws InvalidMarshallableException {
        final StringBuilder sb = acquireStringBuilder();

        // Extract the type literal
        getValueIn().text(sb);

        // Remove the '@' prefix from the type literal
        sb.deleteCharAt(0);
        destWire.getValueOut().typePrefix(sb);

        // Consume any padding characters (e.g., whitespace)
        consumePadding();
        int ch = bytes.readUnsignedByte();
        if (ch != ':')
            throw new IORuntimeException("Expected a ':' after the type " + sb + " but got a " + (char) ch);

        // Recursively copy the associated value after the colon
        consumePadding();
        boolean nestedType = peekNextByte() == '{'
                && bytes.peekUnsignedByte(bytes.readPosition() + 1) == '"'
                && bytes.peekUnsignedByte(bytes.readPosition() + 2) == '@';
        if (nestedType)
            enterContainer();
        try {
            copyOne(destWire, false, false);
        } finally {
            if (nestedType)
                exitContainer();
        }

        consumePadding();
        int ch2 = bytes.readUnsignedByte();
        if (ch2 != '}')
            throw new IORuntimeException("Expected a '}' after the type " + sb + " but got a " + (char) ch);
    }

    /**
     * Determines if the current position in the byte buffer represents a type prefix.
     * A type prefix is recognized by a leading '"' character followed by '@'.
     *
     * @return True if the current position indicates a type prefix, false otherwise.
     */
    private boolean isTypePrefix() {
        final long rp = bytes.readPosition();
        return bytes.peekUnsignedByte(rp) == '"'
                && bytes.peekUnsignedByte(rp + 1) == '@';
    }

    /**
     * Copies a quoted string value from the input to the given wire output.
     * This method handles escaped characters within the quoted string.
     *
     * @param destWire  destination wire
     * @param quoteChar opening quote character
     * @param inMap Flag indicating if the current position is inside a map structure.
     * @param topLevel Flag indicating if this is the topmost level of the copy operation.
     * @throws InvalidMarshallableException if there's a problem with copying the data.
     */
    private void copyQuote(WireOut destWire, int quoteChar, boolean inMap, boolean topLevel) throws InvalidMarshallableException {
        final StringBuilder sb = acquireStringBuilder();
        if (use8bit) {
            // Extract the quoted text
            while (bytes.readRemaining() > 0) {
                int ch2 = bytes.readUnsignedByte();
                if (ch2 == quoteChar)
                    break;
                sb.append((char) ch2);

                // If an escape character is found, append the following character as well
                if (ch2 == '\\')
                    sb.append((char) bytes.readUnsignedByte());
            }
        } else {
            parseUtf8Until(sb, quoteChar == '"' ? getEscapingQuotes() : getEscapingSingleQuotes());
        }

        // Process any escaped characters within the text
        unescape(sb);

        // Determine how to write the text to the wire based on the provided flags
        if (topLevel) {
            destWire.writeEvent(String.class, sb);
        } else if (inMap) {
            destWire.write(sb);
        } else {
            destWire.getValueOut().text(sb);
        }
    }

    /**
     * Copies a map structure from the input to the given wire output.
     * A map is assumed to be a set of key-value pairs enclosed in curly braces '{}'.
     *
     * @param destWire The wire output to copy the map structure to.
     * @throws InvalidMarshallableException if there's a problem with copying the data.
     */
    private void copyMap(WireOut destWire) throws InvalidMarshallableException {
        enterContainer();
        try {
            destWire.getValueOut().marshallable(out -> {
                consumePadding();

                // Process each key-value pair within the map until the end is reached or the buffer is exhausted
                while (bytes.readRemaining() > 0) {
                    final int ch = peekNextByte();

                    // If we've reached the end of the map, move past the closing brace and exit
                    if (ch == '}') {
                        bytes.readSkip(1);
                        return;
                    }

                    // Process one key-value pair within the map
                    copyOne(destWire, true, false);

                    // After processing a key-value pair, expect either a comma (next pair) or the end of the map
                    expectComma('}');
                }
            });
        } finally {
            exitContainer();
        }
    }

    /**
     * Consumes padding and expects either a comma (indicating another entry) or a given end character.
     *
     * @param closingChar the terminating character that indicates the end of the current
     *                    structure
     */
    private void expectComma(char closingChar) {
        consumePadding();
        final int ch = peekNextByte();

        // If we've reached the expected end character, simply return
        if (ch == closingChar)
            return;

        // If a comma is found, move past it and consume any subsequent padding
        if (ch == ',') {
            bytes.readSkip(1);
            consumePadding();
        } else {
            throw new IORuntimeException("Expected a comma or '" + closingChar + "' not a '" + (char) ch + "'");
        }
    }

    /**
     * Copies a sequence structure from the input to the given wire output.
     * A sequence is assumed to be a list of values enclosed in square brackets '[]'.
     *
     * @param destWire The wire output to copy the sequence to.
     */
    private void copySequence(WireOut destWire) {
        enterContainer();
        try {
            destWire.getValueOut().sequence(out -> {
                // Consume any padding characters (e.g., whitespace) before the sequence content
                consumePadding();

                // Process each value within the sequence until the end is reached or the buffer is almost exhausted
                while (bytes.readRemaining() > 1) {
                    final int ch = peekNextByte();

                    // If we've reached the end of the sequence, move past the closing bracket and exit
                    if (ch == ']') {
                        bytes.readSkip(1);
                        return;
                    }

                    // Process one value within the sequence
                    copyOne(destWire, false, false);

                    // After processing a value, expect either a comma (next value) or the end of the sequence
                    expectComma(']');
                }
            });
        } finally {
            exitContainer();
        }
    }

    /**
     * Peeks at the next byte in the buffer without advancing the read position.
     *
     * @return The next byte from the current read position.
     */
    private int peekNextByte() {
        return bytes.peekUnsignedByte(bytes.readPosition());
    }

    /**
     * Copies a numeric value from the input buffer to the given wire output.
     * The method can handle both integer and decimal numbers. For binary wire outputs,
     * it can distinguish between the two and write the appropriate format. For textual wire outputs,
     * the number is written as is.
     *
     * @param wire The wire output to which the numeric value should be copied.
     */
    private void copyNumber(WireOut wire) {
        // the digits are appended as they are read, so write what separates them from the previous value first
        if (!wire.isBinary() && wire.getValueOut() instanceof YamlWireOut.YamlValueOut)
            ((YamlWireOut<?>.YamlValueOut) wire.getValueOut()).prependSeparator();

        // Move back one position to re-read the first character of the number
        bytes.readSkip(-1);
        long rp = bytes.readPosition();
        boolean floatingPoint = false;

        // Continuously read the buffer until a non-numeric character is encountered
        while (true) {
            int ch2 = peekNextByte();
            switch (ch2) {
                case '+':
                case '-':
                case '0':
                case '1':
                case '2':
                case '3':
                case '4':
                case '5':
                case '6':
                case '7':
                case '8':
                case '9':
                case '.':
                case 'e':
                case 'E':
                    bytes.readSkip(1);
                    // If we're dealing with a binary wire format
                    if (wire.isBinary()) {
                        // Exponent notation is floating point even without a decimal point.
                        floatingPoint |= ch2 == '.' || ch2 == 'e' || ch2 == 'E';
                    } else {
                        // For textual wire formats, simply append the character
                        wire.bytes().append((char) ch2);
                    }
                    break;

                // If we encounter an end of structure character or any non-numeric character, stop parsing
                case '}':
                case ']':
                case ',':
                default:
                    if (wire.isBinary()) {
                        long rl = bytes.readLimit();
                        try {
                            // Set the read position and limit to parse just the number
                            bytes.readPositionRemaining(rp, bytes.readPosition() - rp);

                            // Preserve the integer path for numbers without a fraction or exponent.
                            if (floatingPoint)
                                wire.getValueOut().float64(bytes.parseDouble());
                            else
                                wire.getValueOut().int64(bytes.parseLong());
                        } finally {
                            bytes.readLimit(rl);
                        }
                    } else {
                        // For textual wire outputs, append a comma after the number
                        wire.getValueOut().elementSeparator();
                    }
                    return;
            }
        }
    }

    /**
     * Decides whether {@code s} can be written directly as UTF-8 inside double quotes
     * or must pass through {@link #escape0}.
     * <p>
     * Valid UTF-16 surrogate pairs in UTF-8 mode are emitted literally as standard 4-byte UTF-8
     * (RFC 8259), while lone/unpaired surrogates continue to require <code>&#92;uXXXX</code> escaping.
     */
    @NotNull
    @Override
    protected Quotes needsQuotes(@NotNull CharSequence s) {
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            if (ch == '"' || ch < ' ' || ch == '\\')
                return Quotes.DOUBLE;
            if (use8bit && ch > 127)
                return Quotes.DOUBLE;
            if (Character.isHighSurrogate(ch)) {
                if (literalSupplementaryUtf8 && !use8bit && i + 1 < len && Character.isLowSurrogate(s.charAt(i + 1))) {
                    i++;
                } else {
                    return Quotes.DOUBLE;
                }
            } else if (Character.isLowSurrogate(ch)) {
                return Quotes.DOUBLE;
            }
        }
        return Quotes.NONE;
    }

    @Override
    void escape(@NotNull CharSequence s) {
        bytes.writeUnsignedByte('"');
        if (needsQuotes(s) == Quotes.NONE) {
            appendJsonUtf8(s);
        } else {
            escape0(s, Quotes.DOUBLE);
        }
        bytes.writeUnsignedByte('"');
    }

    /**
     * Writes {@code s} as standard RFC 8259 UTF-8, encoding valid UTF-16 surrogate pairs
     * as 4-byte UTF-8 sequences rather than 6-byte CESU-8.
     */
    private void appendJsonUtf8(@NotNull CharSequence s) {
        int len = s.length();
        boolean hasSurrogate = false;
        for (int i = 0; i < len; i++) {
            if (Character.isSurrogate(s.charAt(i))) {
                hasSurrogate = true;
                break;
            }
        }
        if (!hasSurrogate) {
            bytes.appendUtf8(s);
            return;
        }
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            if (Character.isHighSurrogate(ch) && i + 1 < len && Character.isLowSurrogate(s.charAt(i + 1))) {
                bytes.appendUtf8(Character.toCodePoint(ch, s.charAt(++i)));
            } else {
                bytes.appendUtf8(ch);
            }
        }
    }

    @Override
    protected <ACS extends Appendable & CharSequence> void parseUtf8Until(@NotNull ACS destination,
                                                                           @NotNull StopCharTester stopTester) {
        AppendableUtil.setLength(destination, 0);
        try {
            while (bytes.readRemaining() > 0) {
                int b1 = bytes.readUnsignedByte();
                if (b1 < 0x80) {
                    if (stopTester.isStopChar(b1))
                        return;
                    destination.append((char) b1);
                } else if ((b1 & 0xE0) == 0xC0) {
                    int b2 = readContinuationByte();
                    char c = (char) (((b1 & 0x1F) << 6) | (b2 & 0x3F));
                    if (stopTester.isStopChar(c))
                        return;
                    destination.append(c);
                } else if ((b1 & 0xF0) == 0xE0) {
                    int b2 = readContinuationByte();
                    int b3 = readContinuationByte();
                    char c = (char) (((b1 & 0x0F) << 12) | ((b2 & 0x3F) << 6) | (b3 & 0x3F));
                    if (stopTester.isStopChar(c))
                        return;
                    destination.append(c);
                } else if ((b1 & 0xF8) == 0xF0) {
                    int b2 = readContinuationByte();
                    int b3 = readContinuationByte();
                    int b4 = readContinuationByte();
                    int cp = ((b1 & 0x07) << 18) | ((b2 & 0x3F) << 12) | ((b3 & 0x3F) << 6) | (b4 & 0x3F);
                    if (cp < 0x10000 || cp > 0x10FFFF)
                        throw new UTFDataFormatRuntimeException("Malformed 4-byte UTF-8 code point: 0x" + Integer.toHexString(cp));
                    char high = Character.highSurrogate(cp);
                    if (stopTester.isStopChar(high))
                        return;
                    if (destination instanceof Bytes<?>) {
                        ((Bytes<?>) destination).appendUtf8(cp);
                    } else {
                        destination.append(high);
                        destination.append(Character.lowSurrogate(cp));
                    }
                } else {
                    throw new UTFDataFormatRuntimeException("Malformed UTF-8 lead byte: 0x" + Integer.toHexString(b1));
                }
            }
        } catch (IOException e) {
            throw new IORuntimeException(e);
        }
    }

    private int readContinuationByte() {
        if (bytes.readRemaining() == 0)
            throw new UTFDataFormatRuntimeException("Truncated UTF-8 sequence");
        int b = bytes.readUnsignedByte();
        if ((b & 0xC0) != 0x80)
            throw new UTFDataFormatRuntimeException("Malformed UTF-8 continuation byte: 0x" + Integer.toHexString(b));
        return b;
    }

    /**
     * Escapes special characters in a CharSequence as per JSON String encoding standards detailed in RFC 8259, Section 7.
     * Valid UTF-16 surrogate pairs are emitted literally as standard 4-byte UTF-8 in UTF-8 mode,
     * while lone/unpaired surrogates and control characters are escaped as <code>&#92;uXXXX</code>.
     *
     * @param s The CharSequence to escape.
     * @param quotes Specifies the type of quotes used in the CharSequence and guides escaping.
     */
    @Override
    protected void escape0(@NotNull CharSequence s, @NotNull Quotes quotes) {
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);

            // Switch on each character and apply the appropriate escape sequence
            switch (ch) {
                case '\b': // Backspace
                    bytes.append("\\b");
                    break;
                case '\t': // Horizontal tab
                    bytes.append("\\t");
                    break;
                case '\f': // Form feed
                    bytes.append("\\f");
                    break;
                case '\n': // Line feed
                    bytes.append("\\n");
                    break;
                case '\r': // Carriage return
                    bytes.append("\\r");
                    break;
                case '"':
                    // If the character is the same as the quote type, escape it
                    if (ch == quotes.q) {
                        bytes.writeUnsignedByte('\\').writeUnsignedByte(ch);
                    } else {
                        bytes.writeUnsignedByte(ch);
                    }
                    break;
                case '\\': // Backslash
                    bytes.writeUnsignedByte('\\').writeUnsignedByte(ch);
                    break;
                default:
                    if (!use8bit && literalSupplementaryUtf8 && Character.isHighSurrogate(ch)
                            && i + 1 < len && Character.isLowSurrogate(s.charAt(i + 1))) {
                        bytes.appendUtf8(Character.toCodePoint(ch, s.charAt(++i)));
                    } else if (ch < ' ' || ch > 127) {
                        // Control characters, lone surrogates, and non-ASCII BMP characters inside escaped strings
                        appendU4(ch);
                    } else {
                        bytes.append(ch);
                    }
                    break;
            }
        }
    }

    @Override
    public ValueOut writeEvent(Class<?> expectedType, Object eventKey) throws InvalidMarshallableException {
        return super.writeEvent(String.class, "" + eventKey);
    }

    @Override
    public void writeStartEvent() {
    }

    @NotNull
    @Override
    protected StringBuilder readField(@NotNull StringBuilder sb) {
        consumePadding();
        int code = peekCode();
        if (code == '}') {
            sb.setLength(0);
            return sb;
        }
        if (code == '{') {
            if (valueIn.stack.level > 0)
                throw new IORuntimeException("Expected field name, but got { at " + bytes.toDebugString(64));
            valueIn.pushState();
            bytes.readSkip(1);
        }
        return super.readField(sb);
    }

    @Override
    @NotNull
    protected StopCharsTester getStrictEscapingEndOfText() {
        StopCharsTester escaping = ThreadLocalHelper.getTL(STRICT_ESCAPED_END_OF_TEXT_JSON, STRICT_END_OF_TEXT_JSON_ESCAPING);
        // reset it.
        escaping.isStopChar(' ', ' ');
        return escaping;
    }

    class JSONReadDocumentContext extends TextReadDocumentContext {
        private int first;

        public JSONReadDocumentContext(@Nullable Wire wire) {
            super(wire);
        }

        @Override
        public void start() {
            first = bytes.peekUnsignedByte();
            if (first == '{') {
                bytes.readSkip(1);
                long lastOffset = bytes.readLimit() - 1;
                if (bytes.peekUnsignedByte(lastOffset) == '}')
                    bytes.readLimit(lastOffset);
            }
            super.start();
        }

        @Override
        public void close() {
            if (first == '{') {
                consumePadding();
                if (bytes.peekUnsignedByte() == '}')
                    bytes.readSkip(1);
            }
            super.close();
        }
    }

    /**
     * Read document context for JSONL format. Each document can be separated by a newline
     * (JSONL) or a comma (JSON stream).
     */
    static class JSONLReadDocumentContext extends TextReadDocumentContext {
        private int first;
        private long docLimit;
        private long closePos;

        public JSONLReadDocumentContext(@Nullable Wire wire) {
            super(wire);
        }

        @Override
        public void start() {
            wire.getValueIn().resetState();
            Bytes<?> bytes = wire.bytes();

            present = false;
            skipSeparators();

            if (bytes.readRemaining() < 1) {
                closeReadLimit(bytes.readLimit());
                closeReadPosition(bytes.readLimit());
                notComplete = false;
                return;
            }

            final long startPos = bytes.readPosition();
            final long limit = bytes.readLimit();

            findDocumentBounds(bytes, startPos, limit);

            closeReadLimit(limit);
            closeReadPosition(closePos);

            bytes.readLimit(docLimit);
            bytes.readPosition(startPos);

            present = true;

            first = bytes.peekUnsignedByte();
            if (first == '{') {
                bytes.readSkip(1);
                long lastOffset = bytes.readLimit() - 1;
                if (lastOffset >= bytes.readPosition()
                        && bytes.peekUnsignedByte(lastOffset) == '}') {
                    bytes.readLimit(lastOffset);
                }
            }
        }

        private void skipSeparators() {
            final Bytes<?> bytes = wire.bytes();
            final long limit = bytes.readLimit();
            while (bytes.readPosition() < limit) {
                int ch = bytes.peekUnsignedByte();
                if (ch == ',' || ch == '\n' || ch == '\r' || ch == ' ' || ch == '\t') {
                    bytes.readSkip(1);
                    continue;
                }
                break;
            }
        }

        private void findDocumentBounds(Bytes<?> bytes, long startPos, long limit) {
            int depth = 0;
            boolean inString = false;
            boolean escape = false;
            boolean started = false;
            long lastNonSpace = -1;
            long docEnd = -1;
            closePos = limit;

            scan:
            for (long pos = startPos; pos < limit; pos++) {
                int ch = bytes.peekUnsignedByte(pos);
                if (inString) {
                    if (escape) {
                        escape = false;
                        lastNonSpace = pos;
                        continue;
                    }
                    if (ch == '\\') {
                        escape = true;
                        lastNonSpace = pos;
                        continue;
                    }
                    if (ch == '"') {
                        inString = false;
                        lastNonSpace = pos;
                        continue;
                    }
                    lastNonSpace = pos;
                    continue;
                }
                switch (ch) {
                    case '"':
                        inString = true;
                        started = true;
                        lastNonSpace = pos;
                        break;
                    case '{':
                    case '[':
                        depth++;
                        started = true;
                        lastNonSpace = pos;
                        break;
                    case '}':
                    case ']':
                        if (depth > 0) {
                            depth--;
                        }
                        started = true;
                        lastNonSpace = pos;
                        if (depth == 0) {
                            docEnd = pos;
                            closePos = skipDelimiter(bytes, pos + 1, limit);
                            break scan;
                        }
                        break;
                    case ',':
                    case '\n':
                    case '\r':
                        if (depth == 0 && started) {
                            docEnd = lastNonSpace >= startPos ? lastNonSpace : pos - 1;
                            closePos = skipDelimiter(bytes, pos, limit);
                            break scan;
                        }
                        break;
                    default:
                        if (ch > ' ') {
                            started = true;
                            lastNonSpace = pos;
                        }
                        break;
                }
            }

            if (docEnd < startPos) {
                docEnd = lastNonSpace >= startPos ? lastNonSpace : limit - 1;
                closePos = limit;
            }

            docLimit = Math.min(docEnd + 1, limit);
        }

        private long skipDelimiter(Bytes<?> bytes, long pos, long limit) {
            long p = pos;
            while (p < limit) {
                int ch = bytes.peekUnsignedByte(p);
                if (ch == ',' || ch == '\n' || ch == '\r') {
                    p++;
                    if (ch == '\r' && p < limit && bytes.peekUnsignedByte(p) == '\n') {
                        p++;
                    }
                    break;
                }
                if (ch <= ' ') {
                    p++;
                    continue;
                }
                break;
            }
            return p;
        }
    }

    /**
     * The JSONWriteDocumentContext class extends the TextWriteDocumentContext class.
     * It provides a specialized context for writing JSON data, adjusting writing positions
     * and handling JSON-specific syntax such as curly braces.
     *
         */
    class JSONWriteDocumentContext extends TextWriteDocumentContext {
        // Position marker to track the start of a JSON object
        private long start;

        /**
         * Creates a JSON write document context for emitting JSON object syntax.
         *
         * @param wire The wire to be used for writing data
         */
        public JSONWriteDocumentContext(Wire wire) {
            super(wire);
        }

        @Override
        public boolean isEmpty() {
            return wire().bytes().writePosition() == position + 1;
        }

        @Override
        public void start(boolean metaData) {
            int count = this.count;
            super.start(metaData);
            if (count == 0) {
                bytes.append('{');
                start = bytes.writePosition();
            }
        }

        @Override
        public void close() {
            super.close();
            if (count == 0) {
                if (bytes.writePosition() == start) {
                    bytes.writeSkip(-1);
                } else {
                    bytes.append('}');
                }
            }
        }
    }

    /**
     * The JSONValueOut class extends the YamlValueOut class.
     * It provides methods for adjusting and outputting values in JSON format.
     */
    class JSONValueOut extends YamlValueOut {

        @SuppressWarnings("rawtypes")
        @NotNull
        @Override
        public TextWire typeLiteral(@NotNull BiConsumer<Class, Bytes<?>> typeTranslator, Class<?> type) {
            prependSeparator();
            append("{\"@type\":\"");
            typeTranslator.accept(type, bytes);
            append("\"}");
            elementSeparator();
            return wireOut();
        }

        @Override
        protected void trimWhiteSpace() {
            if (bytes.endsWith('\n') || bytes.endsWith(' '))
                bytes.writeSkip(-1);
        }

        @Override
        protected void indent() {
            // No-op.
        }

        @NotNull
        @Override
        public String nullOut() {
            return "null";
        }

        /**
         * Writes a CharSequence as a JSON string in lowercase, without creating a new String object.
         * This is optimized for enum names which are typically simple ASCII identifiers.
         *
         * @param s the CharSequence to write in lowercase
         * @return the WireOut for chaining
         */
        @NotNull
        private WireOut textLowerCase(@NotNull CharSequence s) {
            prependSeparator();
            bytes.writeUnsignedByte('"');
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                bytes.writeUnsignedByte(Character.toLowerCase(ch));
            }
            bytes.writeUnsignedByte('"');
            elementSeparator();
            return wireOut();
        }

        @NotNull
        @Override
        public <E extends Enum<E>> WireOut asEnum(@Nullable E e) {
            if (e == null) {
                return text((String) null);
            }
            if (useLowerCaseEnums) {
                return textLowerCase(e.name());
            }
            return text(e.name());
        }

        @SuppressWarnings("deprecation")
        @NotNull
        @Override
        public WireOut untypedObject(@Nullable Object value) throws InvalidMarshallableException {
            // Handle enum serialization with lowercase option
            if (ValueOut.isAnEnum(value)) {
                String name = value instanceof DynamicEnum
                        ? ((DynamicEnum) value).name()
                        : ((Enum) value).name();
                if (useLowerCaseEnums) {
                    return textLowerCase(name);
                }
                return text(name);
            }
            return super.untypedObject(value);
        }

        @NotNull
        @Override
        public JSONWire typeLiteral(@Nullable CharSequence type) {

            startBlock('{');
            bytes.append("\"@type\":\"").append(String.valueOf(type)).append("\"");
            endBlock('}');

            return (JSONWire) wireOut();
        }

        @NotNull
        @Override
        public JSONValueOut typePrefix(@NotNull CharSequence typeName) {
            if (useTypes) {
                boolean nested = bytes.peekUnsignedByte(bytes.writePosition() - 1) == '{';
                if (!nested)
                    startBlock('{');
                bytes.append("\"@");
                bytes.append(applyAsAlias(classLookup, typeName));
                bytes.append("\":");
                if (nested) {
                    if (valueOutFromStart == null)
                         valueOutFromStart = new JSONValueOutFromStart();
                    return valueOutFromStart;
                }
            }
            return this;
        }

        private CharSequence applyAsAlias(ClassLookup classLookup, CharSequence typeName) {
            // TODO use classLookup.applyAsAlias(typeName);
            try {
                return classLookup.nameFor(classLookup.forName(typeName));
            } catch (Exception e) {
                return typeName;
            }
        }

        @Override
        public void endTypePrefix() {
            super.endTypePrefix();
            if (useTypes) {
                endBlock('}');
                elementSeparator();
            }
        }

        @Override
        public void elementSeparator() {
            sep = COMMA;
        }

        @Override
        protected void asTestQuoted(String s, Quotes quotes) {
            bytes.append('"');
            escape0(s, quotes);
            bytes.append('"');
        }

        @Override
        protected void popState() {
            // Do nothing: JSON writer has no stack state to restore here
        }

        @Override
        protected void pushState() {
            leaf = true;
        }

        @Override
        protected void afterOpen() {
            sep = EMPTY;
        }

        @Override
        protected void afterClose() {
            // Do nothing: separator and state handled by higher-level logic
        }

        @Override
        protected void addNewLine(long pos) {
            // Do nothing: JSON output remains on a single line by design here
        }

        @Override
        protected void newLine() {
            // Do nothing: pretty printing not enabled in this writer
        }

        @Override
        protected void endField() {
            sep = COMMA;
        }

        @Override
        protected void fieldValueSeperator() {
            bytes.writeUnsignedByte(':');
        }

        @Override
        public void writeComment(@NotNull CharSequence s) {
            // Do nothing: JSON has no native comments
        }

        /**
         * Write a double value to the given bytes. IEEE754 non-finite values (NaN, Infinity) are
         * quoted as JSON strings since they have no numeric representation in JSON. Finite values,
         * including large magnitudes, are written as unquoted JSON numbers.
         *
         * @param bytes The bytes to append the stringified double value to
         * @param value The double value to convert to a string
         */
        @Override
        protected void writeSpecialDoubleValueToBytes(Bytes<?> bytes, double value) {
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                bytes.append('"');
                bytes.append(Double.toString(value));
                bytes.append('"');
            } else {
                bytes.append(Double.toString(value));
            }
        }

        /**
         * Write a float value to the given bytes. IEEE754 non-finite values (NaN, Infinity) are
         * quoted as JSON strings since they have no numeric representation in JSON. Finite values,
         * including large magnitudes, are written as unquoted JSON numbers.
         *
         * @param bytes The bytes to append the stringified float value to
         * @param value The float value to convert to a string
         */
        @Override
        protected void writeSpecialFloatValueToBytes(Bytes<?> bytes, float value) {
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                bytes.append('"');
                bytes.append(Float.toString(value));
                bytes.append('"');
            } else {
                bytes.append(Float.toString(value));
            }
        }

        @NotNull
        @Override
        public JSONWire rawText(CharSequence value) {
            bytes.writeByte((byte) '\"');
            super.rawText(value);
            bytes.writeByte((byte) '\"');
            return JSONWire.this;
        }

        @Override
        public @NotNull JSONWire date(LocalDate localDate) {
            return (JSONWire) text(localDate.toString());
        }

        @Override
        public @NotNull JSONWire dateTime(LocalDateTime localDateTime) {
            return (JSONWire) text(localDateTime.toString());
        }

        @Override
        public @NotNull <V> JSONWire object(@NotNull Class<? extends V> expectedType, V v) throws InvalidMarshallableException {
            return (JSONWire) (useTypes ? super.object(v) : super.object(expectedType, v));
        }

        @Override
        public @NotNull JSONValueOut typePrefix(Class<?> type) {
            if (type.isPrimitive() || isWrapper(type) || type.isEnum()) {
                // Do nothing because there are no other alternatives
                // and thus, the type is implicitly given in the declaration.
                return this;
            } else {
                return (JSONValueOut) super.typePrefix(type);
            }
        }

        @NotNull
        @Override
        public JSONWire bytes(@Nullable BytesStore<?, ?> value) {
            if (tagBinary && value != null)
                return bytes("!binary", value.toByteArray());
            return (JSONWire) super.bytes(value);
        }

        @NotNull
        @Override
        public JSONWire bytes(@NotNull String type, @Nullable byte[] value) {
            if (value == null)
                return (JSONWire) nu11();
            if (tagBinary && !useTypes && "!binary".equals(type))
                return (JSONWire) marshallable(w -> w.write("@!binary").text(Base64.getEncoder().encodeToString(value)));
            return (JSONWire) super.bytes(type, value);
        }

        @NotNull
        @Override
        public JSONWire bytes(@NotNull String type, @Nullable BytesStore<?, ?> value) {
            if (value == null)
                return (JSONWire) super.bytes(type, value);
            return bytes(type, value.toByteArray());
        }

        @SuppressWarnings("unchecked")
        @Override
        public @NotNull <K, V> JSONWire marshallable(@Nullable Map<K, V> map, @NotNull Class<K> kClass, @NotNull Class<V> vClass, boolean leaf) throws InvalidMarshallableException {
            return (JSONWire) super.marshallable(map, (Class<K>) String.class, vClass, leaf);
        }

        @Override
        public @NotNull JSONWire time(final LocalTime localTime) {
            // Todo: fix quoted text
            return (JSONWire) super.time(localTime);
            /*return text(localTime.toString());*/
        }
    }

    class JSONValueOutFromStart extends JSONValueOut {
        @Override
        public void endTypePrefix() {
            elementSeparator();
        }
    }

    /**
     * The JSONValueIn class extends the TextValueIn class.
     * It provides specialized methods for interpreting values from JSON data,
     * ensuring proper handling of JSON-specific constructs like the "null" value.
     */
    class JSONValueIn extends TextValueIn {

        @Nullable
        private Type consumeTypeLiteral(BiFunction<CharSequence, ClassNotFoundException, Type> unresolvedHandler,
                                        boolean requireQuotedName) {
            long start = bytes.readPosition();
            String clazz = readTypeLiteralName(requireQuotedName);
            if (clazz == null) {
                bytes.readPosition(start);
                return null;
            }
            try {
                return classLookup.forName(clazz);
            } catch (ClassNotFoundRuntimeException e1) {
                if (unresolvedHandler != null)
                    unresolvedHandler.apply(clazz, e1.getCause());
                return UnresolvedType.of(clazz);
            }
        }

        @Nullable
        private String readTypeLiteralName(boolean requireQuotedName) {
            consumePadding();
            if (readCode() != '{')
                return null;

            consumePadding();
            if (requireQuotedName && peekCode() != '"')
                return null;
            try (ScopedResource<StringBuilder> resource = Wires.acquireStringBuilderScoped()) {
                StringBuilder sb = resource.get();
                sb.setLength(0);
                text(sb);
                if (!"@type".contentEquals(sb))
                    return null;

                consumePadding();
                if (readCode() != ':')
                    return null;
                consumePadding();
                if (requireQuotedName && peekCode() != '"')
                    return null;
                sb.setLength(0);
                text(sb);
                String name = sb.toString().trim();
                if (name.isEmpty())
                    return null;
                consumePadding();
                if (bytes.readRemaining() == 0 || bytes.readChar() != '}')
                    return null;
                consumePadding();
                if (bytes.readRemaining() > 0 && peekCode() == ',')
                    bytes.readSkip(1);
                return name;
            }
        }

        /**
         * Determines if the current value represents a JSON null value.
         *
         * @return True if the value is "null" in the JSON context; otherwise, False.
         *         When true, it consumes the "null" and moves to the next token.
         *         When false, no data is read, only peaked.
         */
        @Override
        public boolean isNull() {
            consumePadding();

            if (peekStringIgnoreCase("null") && isScalarEnd(bytes.readPosition() + 4)) {
                bytes.readSkip(4);
                // Skip to the next token, consuming any padding and/or a comma
                consumePadding(1);

                // discard the text after it.
                //  text(acquireStringBuilder());
                return true;
            }

            return false;
        }

        @Override
        protected boolean isASeparator(int nextChar) {
            return true;
        }

        /**
         * Consume the single-member binary object emitted by the typed JSON writer.
         * A plain string may be literal text even when it is valid base64.
         */
        @Nullable
        byte[] readBinaryWrapper() {
            consumePadding();
            if (peekCode() != '{')
                return null;
            final long start = bytes.readPosition();
            final long startOfLine = lineStart;
            boolean consumed = false;
            try {
                bytes.readSkip(1);
                consumePadding();
                if (peekCode() != '"')
                    return null;
                final String encoded;
                try (ScopedResource<StringBuilder> resource = Wires.acquireStringBuilderScoped()) {
                    final StringBuilder text = resource.get();
                    textTo(text);
                    if (!"@!binary".contentEquals(text))
                        return null;
                    consumePadding();
                    if (readCode() != ':')
                        return null;
                    consumePadding();
                    if (peekCode() != '"')
                        return null;
                    textTo(text);
                    consumePadding();
                    if (readCode() != '}')
                        return null;
                    encoded = text.toString();
                }
                final byte[] decoded;
                try {
                    decoded = Base64.getDecoder().decode(encoded);
                } catch (IllegalArgumentException e) {
                    throw new IORuntimeException("Invalid base64 in JSON @!binary value", e);
                }
                consumePadding(1);
                consumed = true;
                return decoded;
            } finally {
                if (!consumed) {
                    bytes.readPosition(start);
                    lineStart = startOfLine;
                }
            }
        }

        @Override
        public byte[] bytes(byte[] using) {
            consumePadding();
            if (peekCode() != '"' && peekCode() != '{' && isNull())
                return null;
            final byte[] decoded = readBinaryWrapper();
            if (decoded == null)
                return super.bytes(using);
            if (using == null || using.length != decoded.length)
                return decoded;
            System.arraycopy(decoded, 0, using, 0, decoded.length);
            return using;
        }

        @Override
        @NotNull
        public WireIn bytes(@NotNull BytesOut<?> toBytes) {
            toBytes.clear();
            consumePadding();
            if (peekCode() != '"' && peekCode() != '{' && isNull())
                return JSONWire.this;
            return super.bytes(toBytes);
        }

        @Nullable
        @Override
        public Bytes<?> textTo(@NotNull Bytes<?> toBytes) {
            toBytes.clear();
            consumePadding();
            if (peekCode() != '"' && isNull())
                return null;
            return super.textTo(toBytes);
        }

        @Override
        @NotNull
        public WireIn bytes(@NotNull ReadBytesMarshallable reader) {
            final byte[] decoded = readBinaryWrapper();
            if (decoded == null)
                return super.bytes(reader);
            final Bytes<?> payload = Bytes.wrapForRead(decoded);
            try {
                reader.readMarshallable(payload);
            } finally {
                payload.releaseLast();
            }
            return JSONWire.this;
        }

        @Override
        public @Nullable Object object() throws InvalidMarshallableException {
            return useTypes ? parseType() : super.object();
        }

        @Override
        public <E> @Nullable E object(@Nullable Class<E> clazz) throws InvalidMarshallableException {
            return object(null, clazz, true);
        }

        @Override
        public <E> E object(@Nullable E using, @Nullable Class<? extends E> clazz) throws InvalidMarshallableException {
            return object(using, clazz, true);
        }

        @Override
        public <E> E object(@Nullable E using, @Nullable Class<? extends E> clazz, boolean bestEffort) throws InvalidMarshallableException {
            if (useTypes)
                return parseType(using, clazz, bestEffort);
            E literal = declaredTypeLiteral(clazz);
            return literal != null ? literal : super.object(using, clazz, bestEffort);
        }

        @Override
        public <E> E object(@Nullable Function<Class<? extends E>, E> usingFunction,
                            @Nullable Class<? extends E> clazz) throws InvalidMarshallableException {
            if (!useTypes) {
                E literal = declaredTypeLiteral(clazz);
                if (literal != null)
                    return literal;
            }
            return super.object(usingFunction, clazz);
        }

        @Nullable
        private <E> E declaredTypeLiteral(@Nullable Class<? extends E> clazz) {
            if (clazz != Class.class && clazz != Type.class)
                return null;
            long start = bytes.readPosition();
            Type literal = consumeTypeLiteral(null, true);
            if (clazz.isInstance(literal))
                return clazz.cast(literal);
            bytes.readPosition(start);
            return null;
        }

        @Override
        public Class<?> typePrefix() {
            return super.typePrefix();
        }

        @Override
        public Object typePrefixOrObject(Class<?> tClass) {
            return super.typePrefixOrObject(tClass);
        }

        @Override
        public Type typeLiteral(BiFunction<CharSequence, ClassNotFoundException, Type> unresolvedHandler) {
            return consumeTypeLiteral(unresolvedHandler, false);
        }

        @Override
        public @Nullable Object marshallable(@NotNull Object object, @NotNull SerializationStrategy strategy) throws BufferUnderflowException, IORuntimeException, InvalidMarshallableException {
            return super.marshallable(object, strategy);
        }

        @Override
        public boolean isTyped() {
            // Either we use types for sure or we might use types...
            return useTypes || super.isTyped();
        }

        /**
         * Parses the type of the object based on the data. If a type definition is present,
         * it will use that to determine the class of the object. Otherwise, it falls back
         * to the default parsing mechanism.
         *
         * @return The parsed object.
         * @throws InvalidMarshallableException If there's an issue with unmarshalling the data.
         */
        private Object parseType() throws InvalidMarshallableException {
            final byte[] binary = readBinaryWrapper();
            if (binary != null)
                return BytesStore.wrap(binary);
            if (!hasTypeDefinition()) {
                return super.object();
            } else {
                final StringBuilder sb = acquireStringBuilder();
                sb.setLength(0);
                consume('{');
                this.wireIn().read(sb);
                final Class<?> clazz = classLookup().forName(sb.subSequence(1, sb.length()));
                boolean nestedTypeDef = hasTypeDefinition();
                if (nestedTypeDef)
                    enterContainer();
                final Object object;
                try {
                    object = parseType(null, clazz, true);
                } finally {
                    if (nestedTypeDef)
                        exitContainer();
                }
                consume('}');
                consumePadding(1);
                return object;
            }
        }

        private void consume(char c) {
            consumePadding();
            if (bytes.peekUnsignedByte() == c)
                bytes.readByte();
        }

        /**
         * Parses the type of the object based on the data and the given parameters. It will
         * either use the provided class or, if a type definition is present in the data, will
         * override with that. If the provided class or object instance is incompatible with the
         * type definition, it will throw a ClassCastException.
         *
         * @param using The object instance to use, or null if not provided.
         * @param clazz The class to parse the object as, or null if not provided.
         * @param bestEffort Indicates whether to give a best effort attempt to parse the object even if it's partially incorrect.
         * @return The parsed object.
         * @throws InvalidMarshallableException If there's an issue with unmarshalling the data.
         * @throws ClassCastException If there's a type mismatch between the provided class or instance and the type definition.
         */
        private <E> E parseType(@Nullable E using, @Nullable Class<? extends E> clazz, boolean bestEffort) throws InvalidMarshallableException {
            if (clazz == Bytes.class || clazz == BytesStore.class || clazz == byte[].class || clazz == Object.class || clazz == null) {
                final byte[] binary = readBinaryWrapper();
                if (binary != null) {
                    if (clazz == byte[].class)
                        return Jvm.uncheckedCast(binary);
                    if (clazz == Bytes.class)
                        return Jvm.uncheckedCast(Bytes.wrapForRead(binary));
                    return Jvm.uncheckedCast(BytesStore.wrap(binary));
                }
            }

            Type aClass = consumeTypeLiteral(null, false);
            if (aClass != null)
                return Jvm.uncheckedCast(aClass);

            if (!hasTypeDefinition())
                return super.object(using, clazz, bestEffort);

            return readTypedObject(using, clazz, bestEffort);
        }

        private <E> E readTypedObject(@Nullable E using, @Nullable Class<? extends E> clazz,
                                      boolean bestEffort) throws InvalidMarshallableException {
            final StringBuilder sb = acquireStringBuilder();
            sb.setLength(0);
            readTypeDefinition(sb);
            final Class<E> overrideClass = Jvm.uncheckedCast(classLookup().forName(sb.subSequence(1, sb.length())));
            if (clazz != null && !clazz.isAssignableFrom(overrideClass))
                throw new ClassCastException("Unable to cast " + overrideClass.getName() + " to " + clazz.getName());
            if (using != null && !overrideClass.isInstance(using))
                throw new ClassCastException("Unable to reuse a " + using.getClass().getName() + " as a " + overrideClass.getName());
            final E result = super.object(using, overrideClass, bestEffort);

            // remove the closing bracket from the type definition
            consumePadding();
            final char endBracket = bytes.readChar();
            assert endBracket == '}' : "Missing end bracket }, got " + endBracket + " from " + bytes;
            consumePadding(1);

            return result;
        }

        /**
         * Checks if the next set of characters in the bytes stream represents a type definition.
         * A type definition is expected to start with the pattern {"@ after consuming any padding.
         *
         * @return true if a type definition is found, false otherwise.
         */
        boolean hasTypeDefinition() {
            final long readPos = bytes.readPosition();
            try {
                // Match {"@ with any padding in between; peek so the end of input (-1) is not read past
                consumePadding();
                if (bytes.peekUnsignedByte() != '{')
                    return false;
                bytes.readSkip(1);
                consumePadding();
                if (bytes.peekUnsignedByte() != '"')
                    return false;
                bytes.readSkip(1);
                consumePadding();
                return bytes.peekUnsignedByte() == '@';
            } finally {
                bytes.readPosition(readPos);
            }
        }

        /**
         * Reads the type definition from the bytes stream into the provided StringBuilder.
         * It assumes that the current position in the bytes stream is the start of the type
         * definition and consumes characters until it encounters a colon (":").
         *
         * @param sb The StringBuilder to which the type definition will be appended.
         * @throws IORuntimeException If the expected opening bracket "{" is not found.
         */
        void readTypeDefinition(StringBuilder sb) {
            consumePadding();
            if (bytes.readChar() != '{')
                throw new IORuntimeException("Type definition should start with '{' but got " + bytes);
            consumePadding();
            text(sb);
            consumePadding();
            final char colon = bytes.readChar();
            assert colon == ':' : "Type definition should include ':' but got " + colon;

        }

        /**
         * Indicates whether types are being used in the current context or not.
         *
         * @return true if types are being used, false otherwise.
         */
        public boolean useTypes() {
            return useTypes;
        }
    }

    /**
     * Configures this wire for JSONL (JSON Lines) output format.
     * JSONL writes one JSON object per line with no type prefixes.
     * Each document is terminated by a newline character.
     *
     * @return this wire configured for JSONL
     * @see <a href="https://jsonlines.org/">JSON Lines specification</a>
     */
    public JSONWire useJsonlDocuments() {
        useTypes(false);
        jsonlMode = true;
        useLowerCaseEnums(true);  // JSONL convention: lowercase enum values
        trimFirstCurly(false);  // Keep object braces
        readContext = new JSONLReadDocumentContext(this);
        writeContext = new JSONLWriteDocumentContext(this);
        return this;
    }

    /**
     * Override methodWriter to preserve JSONL mode.
     * The parent class calls useTextDocuments() which would overwrite JSONL contexts.
     */
    @Override
    @NotNull
    public <T> T methodWriter(@NotNull Class<T> tClass, Class<?>... additional) {
        if (jsonlMode) {
            // In JSONL mode, skip useTextDocuments() to preserve JSONL contexts
            VanillaMethodWriterBuilder<T> builder = new VanillaMethodWriterBuilder<>(tClass,
                    WireType.TEXT,
                    () -> newTextMethodWriterInvocationHandler(tClass));
            for (Class<?> aClass : additional)
                builder.addInterface(aClass);
            builder.marshallableOut(this);
            return builder.build();
        }
        return super.methodWriter(tClass, additional);
    }

    /**
     * Document context for JSONL format that ensures each document is a complete
     * JSON object on its own line. Always wraps content with braces.
     */
    static class JSONLWriteDocumentContext extends TextWriteDocumentContext {
        private long start;

        public JSONLWriteDocumentContext(Wire wire) {
            super(wire);
        }

        @Override
        public void start(boolean metaData) {
            int count = this.count;
            super.start(metaData);
            if (count == 0) {
                wire().bytes().append('{');
                start = wire().bytes().writePosition();
            }
        }

        @Override
        public void close() {
            if (count == 1) {
                Bytes<?> bytes = wire().bytes();
                long writePosition = bytes.writePosition();
                if (writePosition == start) {
                    // Nothing written, remove the opening brace
                    bytes.writeSkip(-1);
                } else if (shouldUnwrapObject(bytes, writePosition)) {
                    long length = writePosition - start;
                    bytes.move(start, start - 1, length);
                    bytes.writePosition(writePosition - 1);
                    bytes.append('\n');
                } else {
                    bytes.append('}');
                    bytes.append('\n');
                }
            }
            super.close();
        }

        private boolean shouldUnwrapObject(Bytes<?> bytes, long writePosition) {
            long first = start;
            while (first < writePosition) {
                int ch = bytes.peekUnsignedByte(first);
                if (ch > ' ') {
                    break;
                }
                first++;
            }
            if (first >= writePosition || bytes.peekUnsignedByte(first) != '{') {
                return false;
            }
            long last = writePosition - 1;
            while (last >= start) {
                int ch = bytes.peekUnsignedByte(last);
                if (ch > ' ') {
                    break;
                }
                last--;
            }
            return last > first && bytes.peekUnsignedByte(last) == '}';
        }
    }

    /**
     * Render as a UTF-8 string.
     *
     * @return a UTF-8 string representation of the wire data.
     */
    @Override
    public String toString() {
        return toUtf8String();
    }
}
