/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class FileOutputPathTest {
    @Test
    void appendsToThePathNamedByTheFileUrl(@TempDir Path root) throws Exception {
        Path directory = Files.createDirectory(root.resolve("output files"));
        Path file = directory.resolve("run+one.yaml");
        URL url = URI.create(file.toUri().toASCIIString() + "?append=true").toURL();
        MarshallableOut out = MarshallableOut.builder(url).get();
        out.writeDocument(w -> w.write("first").int32(17));
        out.writeDocument(w -> w.write("second").int32(23));
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertTrue(text.contains("first: 17"));
        assertTrue(text.contains("second: 23"));
    }

    @Test
    void decodesTheFileNameExactlyOnce(@TempDir Path root) throws Exception {
        Path file = root.resolve("rate%20+caf\u00e9.yaml");
        MarshallableOut out = MarshallableOut.builder(file.toUri().toURL()).get();
        out.writeDocument(w -> w.write("rate").int32(19));
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertTrue(text.contains("rate: 19"));
    }

    @Test
    void acceptsAnUnescapedSpaceInAnExistingFileUrl(@TempDir Path root) throws Exception {
        Path file = root.resolve("raw name.yaml");
        // The legacy URL constructor accepts raw spaces that are illegal in a URI.
        @SuppressWarnings("deprecation")
        URL url = new URL(file.toUri().toASCIIString().replace("%20", " "));
        MarshallableOut.builder(url).get().writeDocument(w -> w.write("value").int32(5));
        assertTrue(Files.isRegularFile(file));
    }

    @Test
    void failedWriteClearsBufferedBytesBeforeNextDocument(@TempDir Path root) throws Exception {
        Path target = Files.createDirectory(root.resolve("blocked.yaml"));
        MarshallableOut out = MarshallableOut.builder(target.toUri().toURL()).get();
        org.junit.jupiter.api.Assertions.assertThrows(net.openhft.chronicle.core.io.IORuntimeException.class,
                () -> out.writeDocument(w -> w.write("failed").int32(11)));
        Files.delete(target);
        out.writeDocument(w -> w.write("clean").int32(22));
        String text = new String(Files.readAllBytes(target), StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertFalse(text.contains("failed"), "failed bytes leaked: " + text);
        assertTrue(text.contains("clean: 22"), text);
    }
}
