/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire.internal;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.io.Closeable;
import net.openhft.chronicle.core.io.IORuntimeException;
import net.openhft.chronicle.wire.*;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import static net.openhft.chronicle.bytes.Bytes.allocateElasticOnHeap;

/**
 * This class allows for the serialization of {@link Marshallable} objects and their transmission over HTTP using the POST method.
 * It is conceptually similar to the command
 * {@code curl -H 'Content-Type: application/json; charset=UTF-8' --data-binary '{data}' http://{host}:{port}/url...}.
 * <p>
 * The serialized document is sent as the raw request body; it is not form-encoded. The {@code Content-Type}
 * header reflects the wire format: {@code application/json; charset=UTF-8} for JSON (the only format
 * {@link MarshallableOutBuilder} accepts for http and https), {@code application/yaml; charset=UTF-8} for other
 * text formats and {@code application/octet-stream} for binary formats.
 * <p>
 * The class encapsulates a {@link Wire} which holds the serialized representation. On closure of a document context,
 * the serialized content is posted to the given URL.
 */
@SuppressWarnings("this-escape")
public class HTTPMarshallableOut implements MarshallableOut {

    // The target URL to which serialized data is posted
    private final URL url;

    // The encapsulated Wire object for serialization
    private final Wire wire;

    // The Content-Type header matching the wire format of the request body
    private final String contentType;

    // Document context holder for managing the wire and the HTTP communication
    private final DocumentContextHolder dcHolder = new DocumentContextHolder() {

        // Inline comment about override functionality
        @Override
        public void close() {
            // Logic for managing wire and HTTP communication
            final boolean chainedElement = chainedElement();
            super.close();
            if (chainedElement)
                return;
            if (wire.bytes().isEmpty())
                return;
            try {
                final HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", contentType);
                conn.setRequestMethod("POST");

                try {
                    endWire();
                    try (final OutputStream out = conn.getOutputStream()) {
                        final Bytes<byte[]> bytes = Jvm.uncheckedCast(wire.bytes());
                        final byte[] b = bytes.underlyingObject();
                        assert b != null;
                        out.write(b, 0, (int) bytes.readLimit());
                    }

                    final int responseCode = conn.getResponseCode();
                    if (responseCode < 200 || responseCode >= 300)
                        throw new IORuntimeException("ResponseCode: " + responseCode);

                    Closeable.closeQuietly(conn.getInputStream());
                    Closeable.closeQuietly(conn.getErrorStream());
                } finally {
                    Closeable.closeQuietly(conn);
                }
            } catch (IOException ioe) {
                throw new IORuntimeException(ioe);
            }
            startWire();
        }
    };

    /**
     * Constructs an HTTPMarshallableOut object with the provided builder and wire type.
     *
     * @param builder   The {@link MarshallableOutBuilder} providing configuration details.
     * @param wireType  The type of Wire for serialization.
     */
    public HTTPMarshallableOut(MarshallableOutBuilder builder, WireType wireType) {
        this.url = builder.url();

        if (wireType == WireType.JSON)
            this.wire = new JSONWire(allocateElasticOnHeap()).useTypes(true).trimFirstCurly(true).useTextDocuments();
        else
            this.wire = wireType.apply(allocateElasticOnHeap());

        if (wire instanceof JSONWire)
            this.contentType = "application/json; charset=UTF-8";
        else if (wire.isBinary())
            this.contentType = "application/octet-stream";
        else
            this.contentType = "application/yaml; charset=UTF-8";

        startWire();
    }

    // Method for resetting the wire state
    void startWire() {
        wire.clear();
    }

    // Method for finalizing the wire content
    void endWire() {
        if (!wire.isBinary()) {
            final Bytes<?> bytes = wire.bytes();
            if (bytes.peekUnsignedByte(bytes.writePosition() - 1) >= ' ')
                bytes.append('\n');
        }
    }

    @Override
    public DocumentContext writingDocument(boolean metaData) throws UnrecoverableTimeoutException {
        dcHolder.documentContext(wire.writingDocument(metaData));
        return dcHolder;
    }

    @Override
    public DocumentContext acquireWritingDocument(boolean metaData) throws UnrecoverableTimeoutException {
        dcHolder.documentContext(wire.acquireWritingDocument(metaData));
        return dcHolder;
    }
}
