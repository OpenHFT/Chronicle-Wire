/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.MethodReader;
import net.openhft.chronicle.bytes.ReadBytesMarshallable;
import net.openhft.chronicle.bytes.util.DecoratedBufferOverflowException;
import net.openhft.chronicle.core.io.InvalidMarshallableException;
import net.openhft.chronicle.core.scoped.ScopedResource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.BufferOverflowException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * This interface provides methods for reading marshallable objects. It defines the contract for any
 * entity that is capable of reading marshalled data. The interface incorporates default methods for
 * various reading operations to offer flexibility and extensibility to implementors.
 * <p>
 * Note: This interface assumes that you are familiar with the concept of marshallable objects,
 * which are objects that can be marshalled (converted to byte streams) and unmarshalled
 * (converted back to objects).
 */
@FunctionalInterface
public interface MarshallableIn {

    /**
     * Maximum length of a string that will be interned when read via
     * {@link #readText()}. Strings longer than this are returned without
     * interning. Controlled by system property {@code marshallableIn.intern.size}.
     */
    int MARSHALLABLE_IN_INTERN_SIZE = Integer.getInteger("marshallableIn.intern.size", 128);

    /**
     * Provides a {@code DocumentContext} that can be used to read data from a source. The specific
     * source and the means of reading are determined by the concrete implementation.
     * <p>
     * Binary wires can insert alignment padding between documents. Read the next
     * document through this method to account for padding after the payload.
     *
     * @return A {@code DocumentContext} appropriate for reading from the underlying source.
     */
    @NotNull
    DocumentContext readingDocument();

    /**
     * Convenience wrapper that opens a {@link DocumentContext} using the provided {@code ReadMarshallable}
     * instance, delegates to the supplied reader to consume its contents and closes the context afterwards.
     *
     * @param reader strategy used to read the document
     * @return {@code false} if no document was present
     */
    default boolean readDocument(@NotNull ReadMarshallable reader) throws InvalidMarshallableException {
        try (@NotNull DocumentContext dc = readingDocument()) {
            if (!dc.isPresent())
                return false;
            reader.readMarshallable(dc.wire());
        }
        return true;
    }

    /**
     * Reads bytes using the provided {@code ReadBytesMarshallable} instance. This method handles
     * the extraction of bytes from the source and offers them to the reader for processing.
     *
     * @param reader The mechanism to use for reading the bytes.
     * @return {@code true} if the reading operation was successful, otherwise {@code false}.
     */
    default boolean readBytes(@NotNull ReadBytesMarshallable reader) throws InvalidMarshallableException {
        try (@NotNull DocumentContext dc = readingDocument()) {
            if (!dc.isPresent())
                return false;
            reader.readMarshallable(dc.wire().bytes());
        }
        return true;
    }

    /**
     * Appends bytes from the next document's current read position until the destination
     * is full or the document's read limit is reached.
     * For Wire read contexts, closing the read context consumes the document, including any
     * uncopied suffix.
     * To check the length before copying, open a {@link #readingDocument()} context,
     * compare the wire bytes' remaining length with the destination's remaining write space,
     * and copy manually within that context rather than nesting {@code readBytes}.
     *
     * @param using destination at its current write position
     * @return {@code true} if a document was present, even if zero bytes fitted;
     *         {@code false} if no document was present
     */
    default boolean readBytes(@NotNull Bytes<?> using) throws InvalidMarshallableException {
        try (@NotNull DocumentContext dc = readingDocument()) {
            if (!dc.isPresent())
                return false;
            Bytes<?> bytes = dc.wire().bytes();
            long len = Math.min(using.writeRemaining(), bytes.readRemaining());
            using.write(bytes, bytes.readPosition(), len);
            bytes.readSkip(len);
        }
        return true;
    }

    /**
     * Appends the whole next document to the destination. If it does not fit, this
     * method leaves the destination unchanged and asks the read context to roll back.
     * Retry the same document only when the context supports rollback on close.
     * A context using the default {@link DocumentContext#rollbackOnClose()} may consume it.
     *
     * @param using destination at its current write position
     * @return {@code true} if a document was copied, {@code false} if none was present
     * @throws BufferOverflowException if the document exceeds the remaining write space
     */
    default boolean readBytesFully(@NotNull Bytes<?> using) throws InvalidMarshallableException, BufferOverflowException {
        try (DocumentContext dc = readingDocument()) {
            if (!dc.isPresent())
                return false;
            Bytes<?> bytes = dc.wire().bytes();
            long length = bytes.readRemaining();
            long space = using.writeRemaining();
            if (length > space) {
                dc.rollbackOnClose();
                throw new DecoratedBufferOverflowException(
                        "Document of " + length + " bytes does not fit in writeRemaining " + space);
            }
            using.write(bytes, bytes.readPosition(), length);
            bytes.readSkip(length);
            return true;
        }
    }

    /**
     * Retrieves the next available message as a {@code String} from the underlying source. This
     * method aims to simplify string-based message reading and provides the capability to
     * handle large messages efficiently using string interning.
     *
     * @return The message as a {@code String} if available, otherwise {@code null}.
     */
    @Nullable
    default String readText() throws InvalidMarshallableException {
        try (@NotNull DocumentContext dc = readingDocument()) {
            if (!dc.isPresent()) {
                return null;
            }
            try (ScopedResource<StringBuilder> stlSb = Wires.acquireStringBuilderScoped()) {
                StringBuilder sb = stlSb.get();
                dc.wire().getValueIn().text(sb);
                return sb.length() < MARSHALLABLE_IN_INTERN_SIZE
                        ? WireInternal.INTERNER.intern(sb)
                        : sb.toString();
            }
        }
    }

    /**
     * Reads the next available message and populates the provided {@code StringBuilder} with
     * its contents. This method offers flexibility for clients that wish to control the
     * string allocation and reuse the same {@code StringBuilder} for multiple reads.
     *
     * @param sb The {@code StringBuilder} instance to populate with the message content.
     * @return {@code true} if a message was read and the {@code StringBuilder} was populated,
     *         otherwise {@code false}.
     */
    default boolean readText(@NotNull StringBuilder sb) throws InvalidMarshallableException {
        try (@NotNull DocumentContext dc = readingDocument()) {
            if (!dc.isPresent()) {
                sb.setLength(0);
                return false;
            }
            dc.wire().getValueIn().text(sb);
        }
        return true;
    }

    /**
     * Retrieves the next available message and interprets it as a {@code Map} with key-value pairs.
     * The method is designed to be generic, allowing clients to specify the expected key and value types
     * at the call site. If no message is available or the content does not represent a map, appropriate
     * fallbacks like {@code null} or an empty map are returned.
     *
     * @param <K> The expected type of the keys in the map.
     * @param <V> The expected type of the values in the map.
     * @return A {@code Map} constructed from the message, {@code null} if no message is available, or
     *         an empty map if the content does not represent a map.
     */
    @SuppressWarnings("unchecked")
    @Nullable
    default <K, V> Map<K, V> readMap() throws InvalidMarshallableException {
        try (@NotNull DocumentContext dc = readingDocument()) {
            if (!dc.isPresent()) {
                return null;
            }
            final Wire wire = dc.wire();
            if (!wire.hasMore())
                return Collections.emptyMap();
            @NotNull Map<K, V> ret = new LinkedHashMap<>();
            while (wire.hasMore()) {
                @NotNull K key = (K) wire.readEvent(Object.class);
                @Nullable V value = (V) wire.getValueIn().object();
                ret.put(key, value);
            }
            return ret;
        }
    }

    /**
     * Constructs a {@code MethodReader} that can interpret and invoke methods based on the messages
     * present in this reader. The constructed reader will interpret each message as a method call and
     * will use the provided objects to invoke the corresponding methods. Later reads may reuse mutable
     * callback arguments. Copy them before retaining them or passing them to another thread.
     *
     * @param objects Objects that implement the methods serialized to the file. These objects will be
     *                used as the targets for method invocation based on the interpreted messages.
     * @return A {@code MethodReader} set up to read and interpret method calls from this reader's messages.
     */
    @NotNull
    default MethodReader methodReader(Object... objects) {
        return methodReaderBuilder().build(objects);
    }

    /**
     * Provides a builder instance that can be used to construct and configure a {@code MethodReader}
     * suitable for this reader's content. The builder offers flexibility in configuring the
     * {@code MethodReader} to suit specific requirements.
     *
     * @return A {@code VanillaMethodReaderBuilder} for creating and customizing a {@code MethodReader}.
     */
    @NotNull
    default VanillaMethodReaderBuilder methodReaderBuilder() {
        return new VanillaMethodReaderBuilder(this);
    }
}
