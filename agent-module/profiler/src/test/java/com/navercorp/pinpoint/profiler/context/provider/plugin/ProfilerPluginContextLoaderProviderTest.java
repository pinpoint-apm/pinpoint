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
package com.navercorp.pinpoint.profiler.context.provider.plugin;

import com.navercorp.pinpoint.bootstrap.config.ProfilerConfig;
import com.navercorp.pinpoint.bootstrap.config.ProfilerConfigLoader;
import com.navercorp.pinpoint.profiler.instrument.classloading.PluginClassInjector;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/**
 * @author jaehong.kim
 */
public class ProfilerPluginContextLoaderProviderTest {

    @Test
    public void readUrlClassLoaderDetect_notDefined() {
        List<String> urlClassLoaderDetect = ProfilerPluginContextLoaderProvider.readUrlClassLoaderDetect(newConfig(null));

        Assertions.assertEquals(PluginClassInjector.DEFAULT_URL_CLASS_LOADER_DETECT, urlClassLoaderDetect);
        Assertions.assertEquals(Arrays.asList("marker", "probe"), urlClassLoaderDetect);
    }

    @Test
    public void readUrlClassLoaderDetect_empty() {
        List<String> urlClassLoaderDetect = ProfilerPluginContextLoaderProvider.readUrlClassLoaderDetect(newConfig(""));

        Assertions.assertEquals(Collections.emptyList(), urlClassLoaderDetect);
    }

    @Test
    public void readUrlClassLoaderDetect_one() {
        Assertions.assertEquals(Collections.singletonList("probe"),
                ProfilerPluginContextLoaderProvider.readUrlClassLoaderDetect(newConfig("probe")));
        Assertions.assertEquals(Collections.singletonList("marker"),
                ProfilerPluginContextLoaderProvider.readUrlClassLoaderDetect(newConfig("marker")));
    }

    @Test
    public void readUrlClassLoaderDetect_trim() {
        List<String> urlClassLoaderDetect = ProfilerPluginContextLoaderProvider.readUrlClassLoaderDetect(newConfig(" probe , marker "));

        Assertions.assertEquals(Arrays.asList("probe", "marker"), urlClassLoaderDetect);
    }

    @Test
    public void readUrlClassLoaderDetect_unknown() {
        // an unknown value is logged and has no effect
        List<String> urlClassLoaderDetect = ProfilerPluginContextLoaderProvider.readUrlClassLoaderDetect(newConfig("markers"));

        Assertions.assertFalse(urlClassLoaderDetect.contains(PluginClassInjector.URL_CLASS_LOADER_DETECT_MARKER));
        Assertions.assertFalse(urlClassLoaderDetect.contains(PluginClassInjector.URL_CLASS_LOADER_DETECT_PROBE));
    }

    private ProfilerConfig newConfig(String urlClassLoaderDetect) {
        Properties properties = new Properties();
        if (urlClassLoaderDetect != null) {
            properties.setProperty(ProfilerPluginContextLoaderProvider.URL_CLASS_LOADER_DETECT_KEY, urlClassLoaderDetect);
        }
        return ProfilerConfigLoader.load(properties);
    }
}
