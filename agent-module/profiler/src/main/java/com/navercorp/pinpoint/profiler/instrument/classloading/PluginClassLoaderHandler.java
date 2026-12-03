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

import com.navercorp.pinpoint.exception.PinpointException;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import com.navercorp.pinpoint.profiler.util.JarReader;
import com.navercorp.pinpoint.profiler.util.JavaAssistUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.util.Objects;

/**
 * Loads the plugin classes by the PluginClassLoader of the target class loader.
 * Only the classes that the target class must see by name are defined into the target class loader.
 *
 * @author jaehong.kim
 */
public class PluginClassLoaderHandler implements ClassInjector {
    private static final String CLASS_EXTENSION = ".class";

    private final Logger logger = LogManager.getLogger(this.getClass());
    private final boolean isDebug = logger.isDebugEnabled();

    private final DefineClass defineClass;
    private final PluginConfig pluginConfig;
    private final JarReader pluginJarReader;
    private final ExposedClassResolver exposedClassResolver = new ExposedClassResolver();

    // resolved once for the plugin jar
    private volatile PluginClassIndex pluginClassIndex;

    public PluginClassLoaderHandler(DefineClass defineClass, PluginConfig pluginConfig) {
        this.defineClass = Objects.requireNonNull(defineClass, "defineClass");
        this.pluginConfig = Objects.requireNonNull(pluginConfig, "pluginConfig");
        this.pluginJarReader = new JarReader(pluginConfig.getPluginJarFile());
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Class<? extends T> injectClass(ClassLoader classLoader, String className) {
        if (classLoader == Object.class.getClassLoader()) {
            throw new IllegalStateException("BootStrapClassLoader");
        }

        try {
            final ClassLoader targetClassLoader = getTargetClassLoader(classLoader);
            if (!isPluginPackage(className, targetClassLoader)) {
                return (Class<T>) targetClassLoader.loadClass(className);
            }
            final PluginClassLoader pluginClassLoader = getPluginClassLoader(targetClassLoader);
            if (isDebug) {
                logger.debug("Load plugin class by plugin class loader. className:{} cl:{}", className, targetClassLoader);
            }
            return (Class<T>) pluginClassLoader.loadClass(className);
        } catch (Exception e) {
            logger.warn("Failed to load plugin class {} with classLoader {}", className, classLoader, e);
            throw new PinpointException("Failed to load plugin class " + className + " with classLoader " + classLoader, e);
        }
    }

    @Override
    public InputStream getResourceAsStream(ClassLoader classLoader, String internalName) {
        try {
            final ClassLoader targetClassLoader = getTargetClassLoader(classLoader);
            final String name = JavaAssistUtils.jvmNameToJavaName(internalName);
            if (!isPluginPackage(name, targetClassLoader)) {
                return targetClassLoader.getResourceAsStream(internalName);
            }
            // The class that is read as a resource is not loaded, but the target class can refer to the exposed classes by name.
            // e.g. the advice of weave()
            final PluginClassLoader pluginClassLoader = getPluginClassLoader(targetClassLoader);
            final String missingClassName = findMissingAdviceReference(pluginClassLoader, toClassName(name));
            if (missingClassName != null) {
                // The advice is not copied. The target class would fail to resolve the class at runtime.
                logger.warn("Failed to expose plugin class {} that the advice {} refers to. classLoader:{}", missingClassName, name, targetClassLoader);
                return null;
            }
            final InputStream inputStream = pluginJarReader.getInputStream(internalName);
            if (inputStream != null) {
                return inputStream;
            }
            if (logger.isInfoEnabled()) {
                logger.info("can not find resource : {} {} ", internalName, pluginConfig.getPluginJarURLExternalForm());
            }
            // fallback
            return targetClassLoader.getResourceAsStream(internalName);
        } catch (Exception e) {
            logger.warn("Failed to load plugin resource as stream {} with classLoader {}", internalName, classLoader, e);
            return null;
        }
    }

    // The class loader of an interceptor is passed as the target class loader. e.g. AnnotatedInterceptorFactory
    private ClassLoader getTargetClassLoader(ClassLoader classLoader) {
        if (classLoader instanceof PluginClassLoader) {
            return ((PluginClassLoader) classLoader).getTargetClassLoader();
        }
        return classLoader;
    }

    // The exposed classes of the plugin jar are defined into the target class loader.
    private PluginClassLoader getPluginClassLoader(ClassLoader targetClassLoader) {
        final PluginClassLoader pluginClassLoader = PluginClassLoaderRegistry.getOrCreate(targetClassLoader, defineClass);
        pluginClassLoader.addPluginJar(pluginConfig, getPluginClassIndex());
        return pluginClassLoader;
    }

    // The resource name of a class ends with the extension. e.g. com.example.Advice.class
    private String toClassName(String name) {
        if (name.endsWith(CLASS_EXTENSION)) {
            return name.substring(0, name.length() - CLASS_EXTENSION.length());
        }
        return name;
    }

    // The exposed class that failed to be defined is tried again.
    private String findMissingAdviceReference(PluginClassLoader pluginClassLoader, String adviceClassName) {
        for (String className : getPluginClassIndex().getAdviceReferences(adviceClassName)) {
            try {
                pluginClassLoader.loadClass(className);
            } catch (ClassNotFoundException | RuntimeException | LinkageError e) {
                if (isDebug) {
                    logger.debug("Failed to expose plugin class {}", className, e);
                }
                return className;
            }
        }
        return null;
    }

    private boolean isPluginPackage(String className, ClassLoader classLoader) {
        return pluginConfig.getPluginPackageFilter().accept(className, classLoader);
    }

    private PluginClassIndex getPluginClassIndex() {
        PluginClassIndex index = this.pluginClassIndex;
        if (index == null) {
            index = exposedClassResolver.resolve(pluginConfig.getPluginJarFile());
            if (isDebug) {
                logger.debug("Resolved plugin classes. pluginJar:{} {} closure:{}", pluginConfig.getPluginJarURLExternalForm(), index, index.getClosureClassNames());
            }
            this.pluginClassIndex = index;
        }
        return index;
    }
}
