/*
 * Copyright 2018 NAVER Corp.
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

import com.navercorp.pinpoint.profiler.instrument.InstrumentEngine;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;

import java.util.List;
import java.util.Objects;

/**
 * @author Woonduk Kang(emeroad)
 */
public class ClassInjectorFactory {

    private final InstrumentEngine instrumentEngine;
    private final BootstrapCore bootstrapCore;
    private final List<String> urlClassLoaderDetect;

    public ClassInjectorFactory(InstrumentEngine instrumentEngine, BootstrapCore bootstrapCore) {
        this(instrumentEngine, bootstrapCore, PluginClassInjector.DEFAULT_URL_CLASS_LOADER_DETECT);
    }

    public ClassInjectorFactory(InstrumentEngine instrumentEngine, BootstrapCore bootstrapCore, List<String> urlClassLoaderDetect) {
        this.instrumentEngine = Objects.requireNonNull(instrumentEngine, "instrumentEngine");
        this.bootstrapCore = Objects.requireNonNull(bootstrapCore, "bootstrapCore");
        this.urlClassLoaderDetect = Objects.requireNonNull(urlClassLoaderDetect, "urlClassLoaderDetect");
    }

    public ClassInjector newClassInjector(PluginConfig pluginConfig) {
        return PluginClassInjector.from(pluginConfig, instrumentEngine, bootstrapCore, urlClassLoaderDetect);
    }
}
