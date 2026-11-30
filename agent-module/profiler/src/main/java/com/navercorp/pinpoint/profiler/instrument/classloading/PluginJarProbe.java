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
import java.util.Objects;

/**
 * Adds the plugin jar by addURL(URL) and checks that the class loader searches it.
 * The added URL is not removed, even if the class loader does not search it.
 *
 * @author jaehong.kim
 */
public class PluginJarProbe implements PlainClassLoaderDetector {

    private final URLClassLoaderHandler urlClassLoaderHandler;

    public PluginJarProbe(URLClassLoaderHandler urlClassLoaderHandler) {
        this.urlClassLoaderHandler = Objects.requireNonNull(urlClassLoaderHandler, "urlClassLoaderHandler");
    }

    @Override
    public boolean isPlainClassLoader(URLClassLoader classLoader) {
        return !urlClassLoaderHandler.isPluginJarSearchable(classLoader);
    }

    @Override
    public String toString() {
        return "probe";
    }
}
