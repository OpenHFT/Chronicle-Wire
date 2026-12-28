/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.bytes.Invocation;
import net.openhft.chronicle.bytes.MethodReader;
import org.junit.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** Fresh processes keep compiler initialisation, failed-class caches and property modes independent. */
public class CodegenFallbackTest {
    private static final String PROPERTY = "disableCodegenFallback";

    public interface Events {
        void event(int value);
    }

    public static class Receiver implements Events {
        int value;
        public void event(int value) { this.value = value; }
    }

    public static class InvalidSource implements GeneratingMethodReaderInterceptorReturns {
        public String generatorId() { return "InvalidSource"; }
        public String codeBeforeCall(Method method, String object, String[] arguments) {
            return "this is deliberately invalid Java;";
        }
        public String codeAfterCall(Method method, String object, String[] arguments) { return ""; }
        public Object intercept(Method method, Object object, Object[] arguments, Invocation invocation) {
            try {
                return invocation.invoke(method, object, arguments);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw net.openhft.chronicle.core.Jvm.rethrow(e);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        boolean strict = VanillaMethodReaderBuilder.isCodegenFallbackDisabled();
        Bytes<?> bytes = Bytes.allocateElasticOnHeap();
        try {
            Wire wire = new BinaryWire(bytes);
            Receiver receiver = new Receiver();
            VanillaMethodReaderBuilder builder = new VanillaMethodReaderBuilder(wire);
            if (scenario.equals("explicit-and-valid")) {
                // Explicit proxy skips classCache, so valid generation can run next in the same JVM.
                System.setProperty("disableReaderProxyCodegen", "true");
                try (MethodReader reader = builder.build(receiver)) {
                    assertTrue(reader instanceof VanillaMethodReader);
                    wire.writeDocument(false, w -> w.write("event").int32(7));
                    assertTrue(reader.readOne());
                    assertEquals(7, receiver.value);
                }
                System.clearProperty("disableReaderProxyCodegen");
                try (MethodReader good = new VanillaMethodReaderBuilder(wire).build(receiver)) {
                    assertTrue(good instanceof AbstractGeneratedMethodReader);
                    wire.writeDocument(false, w -> w.write("event").int32(8));
                    assertTrue(good.readOne());
                    assertEquals(8, receiver.value);
                }
                System.out.println("CHECK_PASSED");
                return;
            }
            if (scenario.equals("source"))
                builder.methodReaderInterceptorReturns(new InvalidSource());
            // Zero-opens Java-Runtime-Compiler compiles without --add-exports=jdk.compiler/com.sun.tools.javac.file.
            if (scenario.equals("access")) {
                try (MethodReader reader = builder.build(receiver)) {
                    assertTrue(reader instanceof AbstractGeneratedMethodReader);
                    wire.writeDocument(false, w -> w.write("event").int32(7));
                    assertTrue(reader.readOne());
                    assertEquals(7, receiver.value);
                }
                System.out.println("CHECK_PASSED");
                return;
            }
            boolean fails = scenario.equals("source");
            if (fails && strict) {
                IllegalStateException first = assertThrows(IllegalStateException.class, () -> builder.build(receiver));
                assertNotNull(first.getCause());
                assertTrue(first.getMessage(), first.getMessage().contains(PROPERTY));
                assertFalse(first.getMessage(), first.getMessage().contains("falling back"));
                IllegalStateException cached = assertThrows(IllegalStateException.class, () -> builder.build(receiver));
                assertTrue(cached.getMessage(), cached.getMessage().contains("previously"));
            } else {
                try (MethodReader reader = builder.build(receiver)) {
                    assertEquals(fails, reader instanceof VanillaMethodReader);
                    wire.writeDocument(false, w -> w.write("event").int32(7));
                    assertTrue(reader.readOne());
                    assertEquals(7, receiver.value);
                }
                if (fails) {
                    // A permissive build must not let its cached failure bypass a later strict build.
                    System.setProperty(PROPERTY, "true");
                    assertThrows(IllegalStateException.class, () -> builder.build(receiver));
                }
            }
            if (scenario.equals("source")) {
                // The invalid interceptor has a distinct generated name; valid generation remains usable.
                System.setProperty(PROPERTY, "true");
                try (MethodReader good = new VanillaMethodReaderBuilder(wire).build(receiver)) {
                    assertTrue(good instanceof AbstractGeneratedMethodReader);
                }
            }
            System.out.println("CHECK_PASSED");
        } finally {
            bytes.releaseLast();
        }
    }

    @Test
    public void sourceFailureHonoursDefaultFalseTrueAndBareFlag() throws Exception {
        for (String value : new String[]{null, "false", "true", ""})
            run("source", value, true);
    }

    @Test
    // Refused, or fell back, while the runtime compiler needed jdk.compiler/com.sun.tools.javac.file exported.
    // Java-Runtime-Compiler COMP-JAVA25-01 (compiler-zero-opens-defineclass) compiles without it.
    public void generationWorksWithoutCompilerAccess() throws Exception {
        assumeTrue(javaVersion() >= 17);
        run("access", null, false);
        run("access", "true", false);
    }

    @Test
    public void validGenerationAndExplicitProxyWorkWithFallbackDisabled() throws Exception {
        run("explicit-and-valid", "true", true);
    }

    @Test
    public void earlyAccessDisablesFallbackUnlessExplicitlyEnabled() throws Exception {
        run("source", "ea", true);
        run("source", "ea-false", true);
    }

    private static int javaVersion() {
        return Integer.parseInt(System.getProperty("java.specification.version").replace("1.", ""));
    }

    private static void run(String scenario, String value, boolean compilerAccess) throws Exception {
        run(scenario, value, compilerAccess, CodegenFallbackTest.class);
    }

    static void run(String scenario, String value, boolean compilerAccess, Class<?> mainClass) throws Exception {
        Path directory = Files.createTempDirectory("codegen fallback ");
        Path log = directory.resolve("child.log");
        List<String> command = new ArrayList<>();
        command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
        if (javaVersion() >= 9) {
            for (String export : new String[]{"java.base/jdk.internal.ref", "java.base/sun.nio.ch", "jdk.unsupported/sun.misc"})
                command.add("--add-exports=" + export + "=ALL-UNNAMED");
            for (String open : new String[]{"java.base/java.lang", "java.base/java.lang.reflect", "java.base/java.io", "java.base/java.util"})
                command.add("--add-opens=" + open + "=ALL-UNNAMED");
            if (compilerAccess)
                command.add("--add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED");
        }
        if ("ea".equals(value)) {
            command.add("-Dchronicle.ea=true");
        } else if ("ea-false".equals(value)) {
            command.add("-Dchronicle.ea=true");
            command.add("-D" + PROPERTY + "=false");
        } else if (value != null) {
            command.add("-D" + PROPERTY + (value.isEmpty() ? "" : "=" + value));
        }
        command.add("-Dchronicle.analytics.disable=true");
        StringBuilder cp = new StringBuilder();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            // Failure must be observable even without an SLF4J provider.
            if (entry.contains("slf4j-simple")) continue;
            if (cp.length() > 0) cp.append(File.pathSeparator);
            cp.append(Paths.get(entry).toAbsolutePath());
        }
        command.addAll(Arrays.asList("-cp", cp.toString(), mainClass.getName(), scenario));
        Process child = null;
        try {
            ProcessBuilder process = new ProcessBuilder(command).directory(directory.toFile())
                    .redirectErrorStream(true).redirectOutput(log.toFile());
            for (String key : new String[]{"JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"})
                process.environment().remove(key);
            child = process.start();
            assertTrue("child timeout", child.waitFor(60, TimeUnit.SECONDS));
            String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
            assertEquals(output, 0, child.exitValue());
            assertTrue(output, Arrays.asList(output.split("\\R")).contains("CHECK_PASSED"));
        } finally {
            if (child != null && child.isAlive()) {
                child.destroyForcibly();
                child.waitFor(10, TimeUnit.SECONDS);
            }
            Files.deleteIfExists(log);
            Files.deleteIfExists(directory);
        }
    }
}
