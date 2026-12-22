/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.profiler.instrument.classloading;

import com.navercorp.pinpoint.common.profiler.concurrent.jsr166.ConcurrentWeakHashMap;
import com.navercorp.pinpoint.exception.PinpointException;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.Objects;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The PluginClassLoader of a target class loader.
 * <p>
 * The PluginClassLoader refers to the target class loader(parent) strongly.
 * A strong reference from this registry would keep the target class loader alive,
 * so the registry holds a weak reference and a class defined into the target class loader holds the strong reference.
 * The two class loaders are collected together.
 *
 * @author jaehong.kim
 */
public final class PluginClassLoaderRegistry {

    static final String ANCHOR_CLASS_NAME = "com.navercorp.pinpoint.profiler.instrument.classloading.PluginClassLoaderAnchor$$";
    private static final String ANCHOR_FIELD_NAME = "pluginClassLoader";

    // Shared by every PluginClassLoaderHandler(one per ProfilerPlugin) and the ClassFileTransformerModuleHandler.
    private static final ConcurrentMap<ClassLoader, Slot> REGISTRY = new ConcurrentWeakHashMap<>();
    private static final AtomicLong ANCHOR_ID = new AtomicLong();

    private PluginClassLoaderRegistry() {
    }

    /**
     * @return null if the target class loader does not have a PluginClassLoader
     */
    public static PluginClassLoader find(ClassLoader targetClassLoader) {
        if (targetClassLoader == null) {
            return null;
        }
        final Slot slot = REGISTRY.get(targetClassLoader);
        if (slot == null) {
            return null;
        }
        return slot.get();
    }

    /**
     * Only the PluginClassLoader that is anchored to the target class loader is returned.
     * The concurrent callers anchor by themselves and get the same PluginClassLoader. No caller waits for another caller.
     */
    public static PluginClassLoader getOrCreate(ClassLoader targetClassLoader, DefineClass defineClass) {
        Objects.requireNonNull(targetClassLoader, "targetClassLoader");
        Objects.requireNonNull(defineClass, "defineClass");

        final Slot slot = getSlot(targetClassLoader);
        final PluginClassLoader exist = slot.get();
        if (exist != null) {
            return exist;
        }
        final PluginClassLoader pluginClassLoader = anchor(targetClassLoader, slot.getAnchorClassName(), defineClass);
        slot.set(pluginClassLoader);
        return pluginClassLoader;
    }

    private static Slot getSlot(ClassLoader targetClassLoader) {
        final Slot exist = REGISTRY.get(targetClassLoader);
        if (exist != null) {
            return exist;
        }
        final Slot slot = new Slot(ANCHOR_CLASS_NAME + ANCHOR_ID.incrementAndGet());
        final Slot old = REGISTRY.putIfAbsent(targetClassLoader, slot);
        if (old != null) {
            return old;
        }
        return slot;
    }

    private static PluginClassLoader anchor(ClassLoader targetClassLoader, String anchorClassName, DefineClass defineClass) {
        try {
            final Class<?> anchorClass = defineAnchorClass(targetClassLoader, anchorClassName, defineClass);
            final Field field = anchorClass.getField(ANCHOR_FIELD_NAME);
            // The target class loader is not called inside the lock.
            synchronized (anchorClass) {
                final Object exist = field.get(null);
                if (exist instanceof PluginClassLoader) {
                    return (PluginClassLoader) exist;
                }
                final PluginClassLoader pluginClassLoader = new PluginClassLoader(targetClassLoader, defineClass);
                field.set(null, pluginClassLoader);
                return pluginClassLoader;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            throw new PinpointException("Failed to anchor the plugin class loader to " + targetClassLoader, e);
        }
    }

    private static Class<?> defineAnchorClass(ClassLoader targetClassLoader, String anchorClassName, DefineClass defineClass) throws ClassNotFoundException {
        try {
            return defineClass.defineClass(targetClassLoader, anchorClassName, newAnchorClassBinary(anchorClassName));
        } catch (RuntimeException | LinkageError e) {
            // defined by another thread. The name is unique to the target class loader, so the class of a parent is not found.
            final Class<?> clazz = Class.forName(anchorClassName, false, targetClassLoader);
            if (clazz.getClassLoader() == targetClassLoader) {
                return clazz;
            }
            throw e;
        }
    }

    // public class PluginClassLoaderAnchor$$ { public static volatile Object pluginClassLoader; }
    private static byte[] newAnchorClassBinary(String anchorClassName) {
        final ClassWriter classWriter = new ClassWriter(0);
        final String internalName = anchorClassName.replace('.', '/');
        classWriter.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, "java/lang/Object", null);
        classWriter.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_VOLATILE, ANCHOR_FIELD_NAME, "Ljava/lang/Object;", null, null).visitEnd();
        classWriter.visitEnd();
        return classWriter.toByteArray();
    }

    // The anchor class name and the PluginClassLoader of a target class loader.
    private static class Slot {
        private final String anchorClassName;
        private volatile WeakReference<PluginClassLoader> reference;

        private Slot(String anchorClassName) {
            this.anchorClassName = anchorClassName;
        }

        private String getAnchorClassName() {
            return anchorClassName;
        }

        private PluginClassLoader get() {
            final WeakReference<PluginClassLoader> reference = this.reference;
            if (reference == null) {
                return null;
            }
            return reference.get();
        }

        private void set(PluginClassLoader pluginClassLoader) {
            this.reference = new WeakReference<>(pluginClassLoader);
        }
    }
}
