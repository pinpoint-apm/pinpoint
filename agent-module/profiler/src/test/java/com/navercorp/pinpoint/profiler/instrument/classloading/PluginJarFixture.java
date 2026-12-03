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

import com.navercorp.pinpoint.common.util.IOUtils;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.library.FixtureLibrary;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspect;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspectHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureConstants;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHolder;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureInterceptor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureNotAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureSetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureUnused;
import com.navercorp.pinpoint.profiler.plugin.JarPlugin;
import com.navercorp.pinpoint.profiler.plugin.Plugin;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import com.navercorp.pinpoint.profiler.plugin.PluginJar;
import com.navercorp.pinpoint.profiler.plugin.PluginPackageClassRequirementFilter;
import com.navercorp.pinpoint.profiler.plugin.PluginPackageFilter;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Builds a plugin jar from the fixture classes.
 *
 * @author jaehong.kim
 */
public final class PluginJarFixture {

    public static final String PLUGIN_PACKAGE = FixtureInterceptor.class.getPackage().getName();
    public static final String LIBRARY_PACKAGE = FixtureLibrary.class.getPackage().getName();

    public static final Class<?>[] PLUGIN_CLASSES = {
            FixtureGetter.class, FixtureSetter.class, FixtureAccessor.class, FixtureHolder.class, FixtureConstants.class,
            FixtureNotAccessor.class, FixtureHelper.class, FixtureUnused.class, FixtureInterceptor.class,
            FixtureAspect.class, FixtureAspectHelper.class
    };

    private PluginJarFixture() {
    }

    public static PluginConfig newPluginConfig(File pluginJarFile) {
        return newPluginConfig(pluginJarFile, Collections.<String>emptyList());
    }

    // requirement : package:class. e.g. Pinpoint-Plugin-Package-Class-Requirements of the manifest
    public static PluginConfig newPluginConfig(File pluginJarFile, List<String> requirements) {
        final PluginJar pluginJar = PluginJar.fromFilePath(pluginJarFile.toPath());
        final Plugin<?> plugin = new JarPlugin<>(pluginJar, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        final PluginPackageFilter packageFilter = new PluginPackageFilter(Collections.singletonList(PLUGIN_PACKAGE));
        final PluginPackageClassRequirementFilter requirementFilter = new PluginPackageClassRequirementFilter(requirements);
        return new PluginConfig(plugin, packageFilter, requirementFilter);
    }

    public static File newPluginJar(Class<?>... classes) throws IOException {
        final File pluginJar = newTempJar();
        try (JarOutputStream jar = newJarOutputStream(pluginJar)) {
            for (Class<?> clazz : classes) {
                addEntry(jar, toEntryName(clazz), readClass(clazz));
            }
        }
        return pluginJar;
    }

    // The plugin jar stays open, so it is deleted on exit.
    public static File newTempJar() throws IOException {
        final File file = File.createTempFile("plugin", ".jar");
        file.deleteOnExit();
        return file;
    }

    public static JarOutputStream newJarOutputStream(File file) throws IOException {
        final Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        final OutputStream out = Files.newOutputStream(file.toPath());
        return new JarOutputStream(out, manifest);
    }

    public static void addEntry(JarOutputStream jar, String name, byte[] bytes) throws IOException {
        jar.putNextEntry(new JarEntry(name));
        jar.write(bytes);
        jar.closeEntry();
    }

    public static String toEntryName(Class<?> clazz) {
        return clazz.getName().replace('.', '/') + ".class";
    }

    public static byte[] readClass(Class<?> clazz) throws IOException {
        try (InputStream in = clazz.getClassLoader().getResourceAsStream(toEntryName(clazz))) {
            return IOUtils.toByteArray(in);
        }
    }

    /**
     * Not a URLClassLoader and not parallel capable.
     * It defines the library classes by itself. The plugin classes are not visible.
     */
    public static class TargetClassLoader extends ClassLoader {
        public TargetClassLoader() {
            super(null);
        }

        public TargetClassLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (!name.equals(FixtureLibrary.class.getName())) {
                throw new ClassNotFoundException(name);
            }
            try {
                final byte[] bytes = readClass(FixtureLibrary.class);
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }
}
