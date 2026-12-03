/*
 * Copyright 2023 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.navercorp.pinpoint.profiler.test;

import com.navercorp.pinpoint.bootstrap.plugin.ProfilerPlugin;
import com.navercorp.pinpoint.exception.PinpointException;
import com.navercorp.pinpoint.profiler.instrument.classloading.ClassInjector;
import com.navercorp.pinpoint.profiler.instrument.classloading.DefineClass;
import com.navercorp.pinpoint.profiler.instrument.classloading.PluginClassLoaderHandler;
import com.navercorp.pinpoint.profiler.plugin.ClassNameFilter;
import com.navercorp.pinpoint.profiler.plugin.ClassNameFilterChain;
import com.navercorp.pinpoint.profiler.plugin.JarPlugin;
import com.navercorp.pinpoint.profiler.plugin.PinpointProfilerPackageSkipFilter;
import com.navercorp.pinpoint.profiler.plugin.Plugin;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import com.navercorp.pinpoint.profiler.plugin.PluginJar;
import com.navercorp.pinpoint.profiler.plugin.PluginPackageClassRequirementFilter;
import com.navercorp.pinpoint.profiler.plugin.PluginPackageFilter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * @author Jongho Moon
 * @author jaehong.kim
 */
public class TestProfilerPluginClassInjector implements ClassInjector {

    private static final Logger LOGGER = LogManager.getLogger(TestProfilerPluginClassInjector.class);

    /**
     * Loads the plugin classes by the plugin class loader, if the plugin is loaded from a jar.
     * Otherwise(e.g. a class directory), the plugin classes on the class path are used.
     */
    public static ClassInjector from(ProfilerPlugin profilerPlugin, DefineClass defineClass) {
        Objects.requireNonNull(profilerPlugin, "profilerPlugin");
        Objects.requireNonNull(defineClass, "defineClass");

        final ClassInjector classPathInjector = new TestProfilerPluginClassInjector();
        final Path pluginJarPath = getPluginJarPath(profilerPlugin);
        if (pluginJarPath == null) {
            LOGGER.info("Use the plugin classes on the class path. plugin:{}", profilerPlugin.getClass().getName());
            return classPathInjector;
        }
        final PluginJar pluginJar = PluginJar.fromFilePath(pluginJarPath);
        final List<String> pluginPackages = pluginJar.getPluginPackages();
        final List<String> pluginPackageRequirements = pluginJar.getPluginPackageRequirements();
        final Plugin<ProfilerPlugin> plugin = new JarPlugin<>(pluginJar, Collections.singletonList(profilerPlugin), pluginPackages, pluginPackageRequirements);
        final List<ClassNameFilter> filters = Arrays.asList(new PinpointProfilerPackageSkipFilter(), new PluginPackageFilter(pluginPackages));
        final ClassNameFilter pluginPackageFilter = new ClassNameFilterChain(filters);
        final ClassNameFilter pluginPackageRequirementFilter = new PluginPackageClassRequirementFilter(pluginPackageRequirements);
        final PluginConfig pluginConfig = new PluginConfig(plugin, pluginPackageFilter, pluginPackageRequirementFilter);

        final ClassInjector pluginClassLoaderInjector = new PluginClassLoaderHandler(defineClass, pluginConfig);
        return new BootstrapSkipClassInjector(classPathInjector, pluginClassLoaderInjector);
    }

    private static Path getPluginJarPath(ProfilerPlugin profilerPlugin) {
        final CodeSource codeSource = profilerPlugin.getClass().getProtectionDomain().getCodeSource();
        if (codeSource == null || codeSource.getLocation() == null) {
            return null;
        }
        try {
            final Path path = Paths.get(codeSource.getLocation().toURI());
            if (Files.isRegularFile(path)) {
                return path;
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    // The PluginClassLoaderHandler does not handle the bootstrap class loader.
    private static class BootstrapSkipClassInjector implements ClassInjector {
        private final ClassInjector bootstrapInjector;
        private final ClassInjector delegate;

        BootstrapSkipClassInjector(ClassInjector bootstrapInjector, ClassInjector delegate) {
            this.bootstrapInjector = Objects.requireNonNull(bootstrapInjector, "bootstrapInjector");
            this.delegate = Objects.requireNonNull(delegate, "delegate");
        }

        @Override
        public <T> Class<? extends T> injectClass(ClassLoader targetClassLoader, String className) {
            if (targetClassLoader == null) {
                return bootstrapInjector.injectClass(null, className);
            }
            return delegate.injectClass(targetClassLoader, className);
        }

        @Override
        public InputStream getResourceAsStream(ClassLoader targetClassLoader, String internalName) {
            if (targetClassLoader == null) {
                return bootstrapInjector.getResourceAsStream(null, internalName);
            }
            return delegate.getResourceAsStream(targetClassLoader, internalName);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T> Class<? extends T> injectClass(ClassLoader targetClassLoader, String className) {
        try {
            return (Class<? extends T>) Class.forName(className, false, targetClassLoader);
        } catch (ClassNotFoundException e) {
            throw new PinpointException("Cannot find class: " + className, e);
        }
    }

    @Override
    public InputStream getResourceAsStream(ClassLoader targetClassLoader, String internalName) {
        targetClassLoader = getClassLoader(targetClassLoader);
        return targetClassLoader.getResourceAsStream(internalName);
    }

    private static ClassLoader getClassLoader(ClassLoader classLoader) {
        if (classLoader == null) {
            return ClassLoader.getSystemClassLoader();
        }
        return classLoader;
    }
}
