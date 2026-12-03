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
import com.navercorp.pinpoint.profiler.instrument.classreading.SimpleClassMetadata;
import com.navercorp.pinpoint.profiler.instrument.classreading.SimpleClassMetadataReader;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Loads the classes of the plugin jars for a target class loader.
 * The parent is the target class loader, so the plugin classes see the classes of the target library.
 * <p>
 * The exposed classes(PluginClassIndex) are never defined by this class loader. They are defined into the target class loader.
 * <p>
 * No lock is held while the target class loader is called or a class is defined.
 * A class transformation runs inside the lock of the target class loader, and the plugin classes call the target class loader at runtime.
 * A lock of this class loader would be taken in both orders.
 *
 * @author jaehong.kim
 */
public class PluginClassLoader extends ClassLoader {

    static {
        registerAsParallelCapable();
    }

    private static final String JAVA_LANG_OBJECT = "java.lang.Object";

    private final Logger logger = LogManager.getLogger(this.getClass());

    private final ClassLoader targetClassLoader;
    private final DefineClass defineClass;

    // key : plugin jar url
    private final ConcurrentMap<String, PluginJar> pluginJarMap = new ConcurrentHashMap<>();
    // key : class name
    private final ConcurrentMap<String, PluginJar> classMap = new ConcurrentHashMap<>();

    public PluginClassLoader(ClassLoader targetClassLoader, DefineClass defineClass) {
        super(Objects.requireNonNull(targetClassLoader, "targetClassLoader"));
        this.targetClassLoader = targetClassLoader;
        this.defineClass = Objects.requireNonNull(defineClass, "defineClass");
    }

    public ClassLoader getTargetClassLoader() {
        return targetClassLoader;
    }

    // for test
    boolean isLoaded(String name) {
        return findLoadedClass(name) != null;
    }

    /**
     * Registers the plugin jar and defines its exposed classes into the target class loader.
     * Concurrent calls do the same work. The result is the same.
     */
    public void addPluginJar(PluginConfig pluginConfig, PluginClassIndex pluginClassIndex) {
        Objects.requireNonNull(pluginConfig, "pluginConfig");
        Objects.requireNonNull(pluginClassIndex, "pluginClassIndex");

        final String pluginJarUrl = pluginConfig.getPluginJarURLExternalForm();
        if (pluginJarMap.containsKey(pluginJarUrl)) {
            return;
        }

        final PluginJar pluginJar = new PluginJar(pluginConfig, pluginClassIndex, this);
        for (String className : pluginClassIndex.getClassNames()) {
            if (pluginConfig.getPluginPackageFilter().accept(className, targetClassLoader)) {
                classMap.putIfAbsent(className, pluginJar);
            }
        }
        for (String className : pluginClassIndex.getExposedClassNames()) {
            if (!classMap.containsKey(className)) {
                continue;
            }
            try {
                exposeClass(pluginJar, className);
            } catch (ClassNotFoundException | RuntimeException | LinkageError e) {
                // The failure of a class must not stop the definition of the other classes.
                // It is tried again and reported when the class is actually loaded.
                if (logger.isDebugEnabled()) {
                    logger.debug("Failed to expose plugin class {} to classLoader {}. pluginJar:{}", className, targetClassLoader, pluginJarUrl, e);
                }
            }
        }
        // marked after the exposed classes are defined
        pluginJarMap.putIfAbsent(pluginJarUrl, pluginJar);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        // The classes defined from outside are found first. e.g. the guarded interceptor
        Class<?> clazz = findLoadedClass(name);
        if (clazz == null) {
            final PluginJar pluginJar = classMap.get(name);
            if (pluginJar == null) {
                clazz = targetClassLoader.loadClass(name);
            } else if (pluginJar.isExposed(name)) {
                clazz = exposeClass(pluginJar, name);
            } else {
                clazz = definePluginClass(pluginJar, name);
            }
        }
        if (resolve) {
            resolveClass(clazz);
        }
        return clazz;
    }

    private Class<?> definePluginClass(PluginJar pluginJar, String name) throws ClassNotFoundException {
        // The same condition as PlainClassLoaderHandler. It is checked when the class is actually defined.
        if (!pluginJar.meetsRequirement(name, targetClassLoader)) {
            throw new ClassNotFoundException(name + " does not meet the requirement");
        }
        final byte[] classBinary = pluginJar.readClass(name);
        if (classBinary == null) {
            throw new ClassNotFoundException(name);
        }
        definePackage(name);
        try {
            return defineClass(name, classBinary, 0, classBinary.length, pluginJar.getProtectionDomain());
        } catch (LinkageError e) {
            // defined by another thread
            final Class<?> clazz = findLoadedClass(name);
            if (clazz != null) {
                return clazz;
            }
            throw e;
        }
    }

    private void definePackage(String className) {
        final int index = className.lastIndexOf('.');
        if (index == -1) {
            return;
        }
        final String packageName = className.substring(0, index);
        if (getPackage(packageName) != null) {
            return;
        }
        try {
            definePackage(packageName, null, null, null, null, null, null, null);
        } catch (IllegalArgumentException ignored) {
            // defined by another thread
        }
    }

    /**
     * Returns the class of the target class loader. It is defined into the target class loader, if it is absent.
     */
    private Class<?> exposeClass(PluginJar pluginJar, String name) throws ClassNotFoundException {
        // The class of the parent class loader is used, if the target class loader finds it.
        final Class<?> exist = findTargetClass(name);
        if (exist != null) {
            return exist;
        }
        if (!pluginJar.meetsRequirement(name, targetClassLoader)) {
            throw new ClassNotFoundException(name + " does not meet the requirement");
        }
        final byte[] classBinary = pluginJar.readClass(name);
        if (classBinary == null) {
            throw new ClassNotFoundException(name);
        }
        // The target class loader cannot find the super types in the plugin jar by itself.
        exposeSuperTypes(classBinary);
        try {
            return defineClass.defineClass(targetClassLoader, name, classBinary);
        } catch (RuntimeException | LinkageError e) {
            // defined by another thread
            final Class<?> clazz = findTargetClass(name);
            if (clazz != null) {
                return clazz;
            }
            throw e;
        }
    }

    private void exposeSuperTypes(byte[] classBinary) throws ClassNotFoundException {
        final SimpleClassMetadata classMetadata = SimpleClassMetadataReader.readSimpleClassMetadata(classBinary);
        final String superClassName = classMetadata.getSuperClassName();
        if (superClassName != null && !JAVA_LANG_OBJECT.equals(superClassName)) {
            exposeSuperType(superClassName);
        }
        for (String interfaceName : classMetadata.getInterfaceNames()) {
            exposeSuperType(interfaceName);
        }
    }

    private void exposeSuperType(String name) throws ClassNotFoundException {
        final PluginJar pluginJar = classMap.get(name);
        if (pluginJar != null) {
            exposeClass(pluginJar, name);
        }
    }

    private Class<?> findTargetClass(String name) {
        try {
            return Class.forName(name, false, targetClassLoader);
        } catch (ClassNotFoundException | LinkageError ignored) {
            return null;
        }
    }

    @Override
    protected URL findResource(String name) {
        for (PluginJar pluginJar : pluginJarMap.values()) {
            final URL url = pluginJar.findResource(name);
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    @Override
    protected Enumeration<URL> findResources(String name) throws IOException {
        final List<URL> urls = new ArrayList<>();
        for (PluginJar pluginJar : pluginJarMap.values()) {
            final URL url = pluginJar.findResource(name);
            if (url != null) {
                urls.add(url);
            }
        }
        return Collections.enumeration(urls);
    }

    @Override
    public String toString() {
        return "PluginClassLoader{" +
                "targetClassLoader=" + targetClassLoader +
                '}';
    }

    private static class PluginJar {
        private final PluginConfig pluginConfig;
        private final PluginClassIndex pluginClassIndex;
        private final JarFile jarFile;
        private final ProtectionDomain protectionDomain;

        private PluginJar(PluginConfig pluginConfig, PluginClassIndex pluginClassIndex, ClassLoader classLoader) {
            this.pluginConfig = pluginConfig;
            this.pluginClassIndex = pluginClassIndex;
            this.jarFile = pluginConfig.getPluginJarFile();
            final CodeSource codeSource = new CodeSource(pluginConfig.getPluginURL(), (Certificate[]) null);
            // The permissions are not bound statically. The policy grants them by the location of the plugin jar, as a URLClassLoader does.
            this.protectionDomain = new ProtectionDomain(codeSource, null, classLoader, null);
        }

        private boolean isExposed(String className) {
            return pluginClassIndex.isExposed(className);
        }

        private boolean meetsRequirement(String className, ClassLoader classLoader) {
            return pluginConfig.getPluginPackageRequirementFilter().accept(className, classLoader);
        }

        private ProtectionDomain getProtectionDomain() {
            return protectionDomain;
        }

        private byte[] readClass(String className) {
            final JarEntry jarEntry = jarFile.getJarEntry(className.replace('.', '/') + ".class");
            if (jarEntry == null) {
                return null;
            }
            InputStream inputStream = null;
            try {
                inputStream = jarFile.getInputStream(jarEntry);
                return IOUtils.toByteArray(inputStream);
            } catch (IOException e) {
                return null;
            } finally {
                IOUtils.closeQuietly(inputStream);
            }
        }

        private URL findResource(String name) {
            if (jarFile.getJarEntry(name) == null) {
                return null;
            }
            try {
                return new URL("jar:" + pluginConfig.getPluginJarURLExternalForm() + "!/" + name);
            } catch (MalformedURLException e) {
                return null;
            }
        }
    }
}
