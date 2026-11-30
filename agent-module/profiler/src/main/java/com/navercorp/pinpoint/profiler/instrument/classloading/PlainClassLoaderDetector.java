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

import java.net.URLClassLoader;

/**
 * Detects a URLClassLoader that does not search the plugin jar added by addURL(URL).
 * Plugin classes are defined directly into the detected class loader.
 *
 * @author jaehong.kim
 */
public interface PlainClassLoaderDetector {

    /**
     * @return true if plugin classes must be defined directly into the class loader
     */
    boolean isPlainClassLoader(URLClassLoader classLoader);
}
