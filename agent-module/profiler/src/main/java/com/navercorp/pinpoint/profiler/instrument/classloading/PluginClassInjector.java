/*
 * Copyright 2017 NAVER Corp.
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

import com.navercorp.pinpoint.exception.PinpointException;
import com.navercorp.pinpoint.profiler.instrument.InstrumentEngine;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.URLClassLoader;
import java.util.Objects;
import java.util.Optional;

/**
 * @author Jongho Moon
 * @author jaehong.kim
 */
public class PluginClassInjector implements ClassInjector {
    private static final String BOOT_JAR_URL_CLASS_LOADER = "org.springframework.boot.loader.net.protocol.jar.JarUrlClassLoader";
    private static final ClassValue<Optional<Field>> BOOT_NESTED_LOADER_FIELD = new ClassValue<Optional<Field>>() {
        @Override
        protected Optional<Field> computeValue(Class<?> type) {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                if (BOOT_JAR_URL_CLASS_LOADER.equals(current.getName())) {
                    try {
                        // Spring Boot 4.2 introduced this lookup path in spring-projects/spring-boot#52246.
                        Field field = current.getDeclaredField("nestedOnlyOptimizedLoader");
                        field.setAccessible(true);
                        return Optional.of(field);
                    } catch (NoSuchFieldException ignored) {
                        // Older Boot loaders do not have the optimization.
                        return Optional.empty();
                    } catch (RuntimeException e) {
                        // InaccessibleObjectException is only available on Java 9+; remove the name check when Java 8 support ends.
                        if (!(e instanceof SecurityException) && !"java.lang.reflect.InaccessibleObjectException".equals(e.getClass().getName())) {
                            throw e;
                        }
                        LogManager.getLogger(PluginClassInjector.class).warn("Cannot inspect Spring Boot loader {}; keeping URL injection", type.getName(), e);
                        return Optional.empty();
                    }
                }
            }
            return Optional.empty();
        }
    };

    private final Logger logger = LogManager.getLogger(PluginClassInjector.class);

    private final ClassLoader bootstrapClassLoader = Object.class.getClassLoader();

    private final BootstrapCore bootstrapCore;
    private final ClassInjector bootstrapClassLoaderHandler;
    private final ClassInjector urlClassLoaderHandler;
    private final ClassInjector plainClassLoaderHandler;

    public static PluginClassInjector from(PluginConfig pluginConfig, InstrumentEngine instrumentEngine, BootstrapCore bootstrapCore) {
        Objects.requireNonNull(pluginConfig, "pluginConfig");

        ClassInjector bootstrapClassLoaderHandler = new BootstrapClassLoaderHandler(pluginConfig, instrumentEngine);
        ClassInjector urlClassLoaderHandler = new URLClassLoaderHandler(pluginConfig);

        final DefineClass defineClass = instrumentEngine.getDefineClass();
        ClassInjector plainClassLoaderHandler = new PlainClassLoaderHandler(defineClass, pluginConfig);
        return new PluginClassInjector(bootstrapCore, bootstrapClassLoaderHandler, urlClassLoaderHandler, plainClassLoaderHandler);
    }

    public PluginClassInjector(BootstrapCore bootstrapCore,
                               ClassInjector bootstrapClassInjector,
                               ClassInjector urlClassLoaderInjector,
                               ClassInjector plainClassLoaderInjector) {
        this.bootstrapCore = Objects.requireNonNull(bootstrapCore, "bootstrapCore");
        this.bootstrapClassLoaderHandler = Objects.requireNonNull(bootstrapClassInjector, "bootstrapClassInjector");
        this.urlClassLoaderHandler = Objects.requireNonNull(urlClassLoaderInjector, "urlClassLoaderInjector");
        this.plainClassLoaderHandler = Objects.requireNonNull(plainClassLoaderInjector, "plainClassLoaderInjector");
    }

    @Override
    public <T> Class<? extends T> injectClass(ClassLoader classLoader, String className) {
        try {
            if (bootstrapCore.isBootstrapPackage(className)) {
                return bootstrapCore.loadClass(className);
            }

            if (bootstrapClassLoader == classLoader) {
                return bootstrapClassLoaderHandler.injectClass(null, className);
            } else if (canAddPluginUrl(classLoader)) {
                return urlClassLoaderHandler.injectClass(classLoader, className);
            } else {
                return plainClassLoaderHandler.injectClass(classLoader, className);
            }
        } catch (Throwable e) {
            // fixed for LinkageError
            logger.warn("Failed to load plugin class {} with classLoader {}", className, classLoader, e);
            throw new PinpointException("Failed to load plugin class " + className + " with classLoader " + classLoader, e);
        }
    }

    @Override
    public InputStream getResourceAsStream(ClassLoader targetClassLoader, String internalName) {
        try {
            if (bootstrapCore.isBootstrapPackageByInternalName(internalName)) {
                return bootstrapCore.openStream(internalName);
            }
            if (targetClassLoader == null) {
                return bootstrapClassLoaderHandler.getResourceAsStream(null, internalName);
            } else if (canAddPluginUrl(targetClassLoader)) {
                return urlClassLoaderHandler.getResourceAsStream(targetClassLoader, internalName);
            } else {
                return plainClassLoaderHandler.getResourceAsStream(targetClassLoader, internalName);
            }
        } catch (Throwable e) {
             logger.warn("Failed to load plugin resource as stream {} with classLoader {}", internalName, targetClassLoader, e);
            return null;
        }
    }

    private static boolean canAddPluginUrl(ClassLoader classLoader) {
        return classLoader instanceof URLClassLoader && !usesBootNestedLoader(classLoader);
    }

    private static boolean usesBootNestedLoader(ClassLoader classLoader) {
        Optional<Field> field = BOOT_NESTED_LOADER_FIELD.get(classLoader.getClass());
        if (field.isPresent()) {
            try {
                // The optimized loader searches only constructor URLs. The field is null in other Boot launch modes.
                return field.get().get(classLoader) != null;
            } catch (IllegalAccessException ignored) {
                return false;
            }
        }
        return false;
    }
}
