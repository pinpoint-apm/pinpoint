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
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Properties;

/**
 * @author jaehong.kim
 */
public class ProfilerPluginContextLoaderProviderTest {

    @Test
    public void isPluginClassLoaderForNested_default() {
        ProfilerConfig profilerConfig = ProfilerConfigLoader.load(new Properties());

        Assertions.assertTrue(ProfilerPluginContextLoaderProvider.isPluginClassLoaderForNested(profilerConfig));
    }

    @Test
    public void isPluginClassLoaderForNested_plugin() {
        Assertions.assertTrue(ProfilerPluginContextLoaderProvider.isPluginClassLoaderForNested(newProfilerConfig("plugin")));
    }

    @Test
    public void isPluginClassLoaderForNested_plain() {
        Assertions.assertFalse(ProfilerPluginContextLoaderProvider.isPluginClassLoaderForNested(newProfilerConfig("plain")));
        Assertions.assertFalse(ProfilerPluginContextLoaderProvider.isPluginClassLoaderForNested(newProfilerConfig(" PLAIN ")));
    }

    @Test
    public void isPluginClassLoaderForNested_unknown() {
        // the plugin class loader, if the value is not plain
        Assertions.assertTrue(ProfilerPluginContextLoaderProvider.isPluginClassLoaderForNested(newProfilerConfig("")));
        Assertions.assertTrue(ProfilerPluginContextLoaderProvider.isPluginClassLoaderForNested(newProfilerConfig("unknown")));
    }

    private ProfilerConfig newProfilerConfig(String springBootNestedHandler) {
        Properties properties = new Properties();
        properties.put(ProfilerPluginContextLoaderProvider.SPRING_BOOT_NESTED_HANDLER, springBootNestedHandler);
        return ProfilerConfigLoader.load(properties);
    }
}
