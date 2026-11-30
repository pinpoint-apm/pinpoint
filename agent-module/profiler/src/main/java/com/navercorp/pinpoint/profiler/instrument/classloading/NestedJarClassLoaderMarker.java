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

import java.net.URL;
import java.net.URLClassLoader;
import java.util.Objects;

/**
 * Identifies the executable jar class loader of Spring Boot 4.2+.
 * It searches only the nested jar URLs given at construction and ignores the URL added by addURL(URL).
 * Spring Boot 4.1 and earlier have the same class loader name, so the class added in 4.2 is used as a marker.
 *
 * @author jaehong.kim
 */
public class NestedJarClassLoaderMarker implements PlainClassLoaderDetector {

    static final String SPRING_BOOT_JAR_URL_CLASS_LOADER = "org.springframework.boot.loader.net.protocol.jar.JarUrlClassLoader";
    static final String SPRING_BOOT_MARKER_RESOURCE = "org/springframework/boot/loader/net/protocol/jar/JarUrlClassLoader$NestedOnlyOptimizedLoader.class";

    private final String classLoaderName;
    private final String markerResourceName;

    public NestedJarClassLoaderMarker() {
        this(SPRING_BOOT_JAR_URL_CLASS_LOADER, SPRING_BOOT_MARKER_RESOURCE);
    }

    NestedJarClassLoaderMarker(String classLoaderName, String markerResourceName) {
        this.classLoaderName = Objects.requireNonNull(classLoaderName, "classLoaderName");
        this.markerResourceName = Objects.requireNonNull(markerResourceName, "markerResourceName");
    }

    @Override
    public boolean isPlainClassLoader(URLClassLoader classLoader) {
        for (Class<?> clazz = classLoader.getClass(); clazz != null; clazz = clazz.getSuperclass()) {
            if (classLoaderName.equals(clazz.getName())) {
                return hasMarker(clazz);
            }
        }
        return false;
    }

    // The marker class is not loaded. Only the class file is looked up.
    private boolean hasMarker(Class<?> clazz) {
        final ClassLoader owner = clazz.getClassLoader();
        final URL marker;
        if (owner == null) {
            marker = ClassLoader.getSystemResource(markerResourceName);
        } else {
            marker = owner.getResource(markerResourceName);
        }
        return marker != null;
    }

    @Override
    public String toString() {
        return "marker";
    }
}
