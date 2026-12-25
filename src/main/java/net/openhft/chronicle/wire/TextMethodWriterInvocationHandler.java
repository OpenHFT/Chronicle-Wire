/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.MethodWriterInvocationHandler;
import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.util.Mocker;
import net.openhft.chronicle.core.util.ObjectUtils;
import org.jetbrains.annotations.NotNull;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A {@link MethodWriterInvocationHandler} that serialises method calls to a
 * text-based {@link MarshallableOut} such as YAML or JSON. Each invocation
 * is wrapped in a {@link WriteDocumentContext} and numeric arguments annotated
 * with {@link LongConversion} are rendered via the associated
 * {@link LongConverter}.
 */
public class TextMethodWriterInvocationHandler extends AbstractMethodWriterInvocationHandler {

    // Supplier for the target {@link MarshallableOut}
    @NotNull
    private final Supplier<MarshallableOut> marshallableOutSupplier;
    // Caches argument converters keyed by {@link Method}
    private final Map<Method, Consumer<Object[]>> visitorConverter = new LinkedHashMap<>();

    /**
     * Creates a handler bound to the supplied interface and target.
     *
     * @param tClass           The class for which this invocation handler is being used.
     * @param marshallableOut  The MarshallableOut instance used for data serialization.
     */
    TextMethodWriterInvocationHandler(Class<?> tClass, @NotNull MarshallableOut marshallableOut) {
        this(tClass, () -> marshallableOut);
    }

    /**
     * Creates a handler that obtains its output destination lazily.
     *
     * @param tClass                  primary interface for the method writer
     * @param marshallableOutSupplier supplier of the text-based output
     */
    public TextMethodWriterInvocationHandler(Class<?> tClass, @NotNull Supplier<MarshallableOut> marshallableOutSupplier) {
        super(tClass);
        this.marshallableOutSupplier = marshallableOutSupplier;
    }

    /**
     * Handles a direct {@code writingDocument()} call on the proxy before
     * deferring to the superclass for normal method processing.
     */
    @Override
    protected Object doInvoke(Object proxy, Method method, Object[] args) {
        if (method.getName().equals("writingDocument") && method.getParameterCount() == 0) {
            MarshallableOut marshallableOut = this.marshallableOutSupplier.get();
            return marshallableOut.writingDocument();
        }
        return super.doInvoke(proxy, method, args);
    }

    /**
     * Converts arguments if needed and writes the method call to the underlying
     * text wire within a {@link WriteDocumentContext}.
     */
    @Override
    protected void handleInvoke(Method method, Object[] args) {
        visitorConverter.computeIfAbsent(method, this::buildConverter)
                .accept(args);

        boolean chained = method.getReturnType().isInterface();
        MarshallableOut marshallableOut = this.marshallableOutSupplier.get();
        try (WriteDocumentContext dc = (WriteDocumentContext) marshallableOut.acquireWritingDocument(false)) {
            try {
                dc.chainedElement(chained);
                Wire wire = dc.wire();
                handleInvoke(method, args, wire);
            } catch (Throwable t) {
                dc.rollbackOnClose();
                throw Jvm.rethrow(t);
            }
        }
    }

    // Shared no-op argument converter
    static final Consumer<Object[]> NOOP_CONSUMER = Jvm.uncheckedCast(Mocker.ignored(Consumer.class));

    /**
     * Builds or retrieves a converter for the first parameter of {@code method}.
     * If it has a {@link LongConversion} annotation (or one annotated with it),
     * numbers are formatted using the stated
     * {@link LongConverter}.
     *
     * @param method source of parameter annotations
     * @return argument consumer for that method
     */
    private Consumer<Object[]> buildConverter(Method method) {
        Consumer<Object[]> result = NOOP_CONSUMER;
        Annotation[][] annotations = method.getParameterAnnotations();
        for (int i = 0; i < annotations.length; i++) {
            for (Annotation annotation : annotations[i]) {
                Class<?> converter = null;
                if (annotation instanceof LongConversion)
                    converter = ((LongConversion) annotation).value();
                else if (annotation.annotationType().isAnnotationPresent(LongConversion.class))
                    converter = annotation.annotationType();
                if (converter != null) {
                    Consumer<Object[]> next = buildLongConverter(converter, i);
                    result = result == NOOP_CONSUMER ? next : result.andThen(next);
                    break;
                }
            }
        }
        return result;
    }

    /**
     * Creates a long converter based on the provided class. The converter will convert the input
     * object to its long representation using the provided LongConverter. It primarily focuses on
     * handling the conversion of numbers to their textual representation in the format dictated by
     * the provided LongConverter.
     *
     * @param value The class representing the desired LongConverter. The class should ideally have
     *              a public static field named "INSTANCE" which holds a pre-created instance of
     *              the converter. If not, a new instance is created using reflection.
     * @param index position of the annotated argument
     * @return a consumer that converts the selected argument.
     * @throws RuntimeException If there is an IllegalAccessException when accessing the "INSTANCE" field.
     */
    @NotNull
    private Consumer<Object[]> buildLongConverter(Class<?> value, int index) {
        LongConverter lc;
        try {
            // Attempt to retrieve a pre-created INSTANCE of the converter.
            lc = (LongConverter) value.getField("INSTANCE").get(null);
        } catch (NoSuchFieldException e) {
            // If there's no INSTANCE field, create a new instance of the converter.
            lc = (LongConverter) ObjectUtils.newInstance(value);
        } catch (IllegalAccessException e) {
            // Throw an exception if there's a problem accessing the field.
            throw new RuntimeException(e);
        }
        LongConverter finalLc = lc;
        return a -> {
            Object argument = a[index];
            CharSequence text;
            if (argument instanceof Character)
                text = finalLc.asText((Character) argument);
            else if (argument instanceof Integer || argument instanceof Short || argument instanceof Byte)
                text = finalLc.asText(((Number) argument).intValue());
            else if (argument instanceof Number)
                text = finalLc.asText(((Number) argument).longValue());
            else
                return;
            a[index] = finalLc.allSafeChars() && text.length() > 0 ? new RawText(text) : text.toString();
        };
    }
}
