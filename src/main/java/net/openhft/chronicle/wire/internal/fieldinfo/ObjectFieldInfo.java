/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire.internal.fieldinfo;

import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.UnsafeMemory;
import net.openhft.chronicle.core.util.ObjectUtils;
import net.openhft.chronicle.wire.BracketType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.Objects;

/**
 * Represents field information for object fields, extending the generic field information capabilities
 * provided by {@link UnsafeFieldInfo}. This class offers direct memory access functionality to get and set
 * object values in objects, leveraging unsafe operations for performance enhancement.
 */
public final class ObjectFieldInfo extends UnsafeFieldInfo {

    /**
     * Constructs an instance of ObjectFieldInfo with the provided details about an object field.
     *
     * @param name        The name of the field.
     * @param type        The type of the field.
     * @param bracketType The bracket type associated with the field.
     * @param field       The actual field representation.
     */
    public ObjectFieldInfo(String name, Class<?> type, BracketType bracketType, @NotNull Field field) {
        super(name, type, bracketType, field);
    }

    @Override
    public @Nullable Object get(Object object) {
        try {
            long offset = getOffset();
            if (offset < 0)
                return super.get(object);
            return UnsafeMemory.unsafeGetObject(object, offset);
        } catch (@NotNull NoSuchFieldException e) {
            Jvm.debug().on(ObjectFieldInfo.class, e);
            return null;
        }
    }

    @Override
    public void set(Object object, Object value) throws IllegalArgumentException {
        try {
            long offset = getOffset();
            if (offset < 0) {
                super.set(object, value);
                return;
            }
            Object value2 = ObjectUtils.convertTo(type, value);
            UnsafeMemory.unsafePutObject(object, offset, value2);
        } catch (@NotNull NoSuchFieldException e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Override
    public boolean isEqual(Object a, Object b) {
        return Objects.deepEquals(get(a), get(b));
    }

    @Override
    public void copy(Object source, Object destination) {
        set(destination, get(source));
    }
}
