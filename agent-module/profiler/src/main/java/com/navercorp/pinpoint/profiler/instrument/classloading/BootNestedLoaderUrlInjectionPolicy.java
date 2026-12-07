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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.net.URLClassLoader;
import java.util.Optional;

/**
 * Allows URL injection unless the class loader is a Spring Boot loader
 * whose nested-only optimized lookup is active, since that lookup ignores appended URLs.
 */
public class BootNestedLoaderUrlInjectionPolicy implements UrlInjectionPolicy {
    private static final String BOOT_JAR_URL_CLASS_LOADER = "org.springframework.boot.loader.net.protocol.jar.JarUrlClassLoader";

    // empty: not a Spring Boot loader, or the loader has no nested-only optimization.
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
                        Logger logger = LogManager.getLogger(BootNestedLoaderUrlInjectionPolicy.class);
                        logger.warn("Cannot inspect Spring Boot loader {}; keeping URL injection", type.getName(), e);
                        return Optional.empty();
                    }
                }
            }
            return Optional.empty();
        }
    };

    @Override
    public boolean supportsUrlInjection(URLClassLoader classLoader) {
        return !usesBootNestedLoader(classLoader);
    }

    private boolean usesBootNestedLoader(URLClassLoader classLoader) {
        Optional<Field> field = BOOT_NESTED_LOADER_FIELD.get(classLoader.getClass());
        if (!field.isPresent()) {
            return false;
        }
        try {
            // The optimized loader searches only constructor URLs. The field is null in other Boot launch modes.
            return field.get().get(classLoader) != null;
        } catch (IllegalAccessException ignored) {
            return false;
        }
    }
}
