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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;

/**
 * @author jaehong.kim
 */
public class NestedJarClassLoaderMarkerTest {

    private static final String CLASS_LOADER_NAME = MarkedClassLoader.class.getName();
    private static final String MARKER_RESOURCE = MarkedClassLoader.Marker.class.getName().replace('.', '/') + ".class";

    @Test
    public void test() {
        NestedJarClassLoaderMarker marker = new NestedJarClassLoaderMarker(CLASS_LOADER_NAME, MARKER_RESOURCE);

        Assertions.assertTrue(marker.isPlainClassLoader(new MarkedClassLoader()));
        // matched by the superclass name
        Assertions.assertTrue(marker.isPlainClassLoader(new MarkedClassLoader() {
        }));
        Assertions.assertFalse(marker.isPlainClassLoader(new URLClassLoader(new URL[0], null)));
    }

    @Test
    public void test_markerNotFound() {
        // the class loader name is the same, but the marker class does not exist
        NestedJarClassLoaderMarker marker = new NestedJarClassLoaderMarker(CLASS_LOADER_NAME, MARKER_RESOURCE + ".notfound");

        Assertions.assertFalse(marker.isPlainClassLoader(new MarkedClassLoader()));
    }

    @Test
    public void test_default() {
        NestedJarClassLoaderMarker marker = new NestedJarClassLoaderMarker();

        Assertions.assertFalse(marker.isPlainClassLoader(new URLClassLoader(new URL[0], null)));
        Assertions.assertFalse(marker.isPlainClassLoader(new MarkedClassLoader()));
    }

    private static class MarkedClassLoader extends URLClassLoader {

        private MarkedClassLoader() {
            super(new URL[0], null);
        }

        private static class Marker {
        }
    }
}
