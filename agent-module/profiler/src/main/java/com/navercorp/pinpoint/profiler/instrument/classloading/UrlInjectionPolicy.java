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
 * Decides whether plugin classes can be exposed to a class loader by appending the plugin URL to it.
 */
public interface UrlInjectionPolicy {

    /**
     * @return true if a URL appended to the class loader is searched by its class and resource lookups
     */
    boolean supportsUrlInjection(URLClassLoader classLoader);
}
