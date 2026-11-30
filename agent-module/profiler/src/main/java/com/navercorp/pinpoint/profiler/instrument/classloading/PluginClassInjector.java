/*
 * Copyright 2017 NAVER Corp.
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

import com.navercorp.pinpoint.common.profiler.concurrent.jsr166.ConcurrentWeakHashMap;
import com.navercorp.pinpoint.exception.PinpointException;
import com.navercorp.pinpoint.profiler.instrument.InstrumentEngine;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentMap;

/**
 * @author Jongho Moon
 * @author jaehong.kim
 */
public class PluginClassInjector implements ClassInjector {
    private final Logger logger = LogManager.getLogger(PluginClassInjector.class);

    // identifies a class loader that is known to ignore addURL(URL), without calling addURL(URL)
    public static final String URL_CLASS_LOADER_DETECT_MARKER = "marker";
    // calls addURL(URL) and checks that the plugin jar is searched
    public static final String URL_CLASS_LOADER_DETECT_PROBE = "probe";
    public static final List<String> DEFAULT_URL_CLASS_LOADER_DETECT = Collections.unmodifiableList(Arrays.asList(URL_CLASS_LOADER_DETECT_MARKER, URL_CLASS_LOADER_DETECT_PROBE));

    private final ClassLoader bootstrapClassLoader = Object.class.getClassLoader();

    private final BootstrapCore bootstrapCore;
    private final ClassInjector bootstrapClassLoaderHandler;
    private final ClassInjector urlClassLoaderHandler;
    private final ClassInjector plainClassLoaderHandler;

    // detects a URLClassLoader that must use the plainClassLoaderHandler. Evaluated in order
    private final List<PlainClassLoaderDetector> plainClassLoaderDetectors;
    // The handler must not change once it is selected.
    // Defining a class that was already loaded from the plugin jar URL causes a LinkageError.
    private final ConcurrentMap<ClassLoader, Boolean> urlClassLoaderCache = new ConcurrentWeakHashMap<>();

    public static PluginClassInjector from(PluginConfig pluginConfig, InstrumentEngine instrumentEngine, BootstrapCore bootstrapCore) {
        return from(pluginConfig, instrumentEngine, bootstrapCore, DEFAULT_URL_CLASS_LOADER_DETECT);
    }

    public static PluginClassInjector from(PluginConfig pluginConfig, InstrumentEngine instrumentEngine, BootstrapCore bootstrapCore,
                                           List<String> urlClassLoaderDetect) {
        Objects.requireNonNull(pluginConfig, "pluginConfig");
        Objects.requireNonNull(urlClassLoaderDetect, "urlClassLoaderDetect");

        ClassInjector bootstrapClassLoaderHandler = new BootstrapClassLoaderHandler(pluginConfig, instrumentEngine);
        final URLClassLoaderHandler urlClassLoaderHandler = new URLClassLoaderHandler(pluginConfig);

        final DefineClass defineClass = instrumentEngine.getDefineClass();
        ClassInjector plainClassLoaderHandler = new PlainClassLoaderHandler(defineClass, pluginConfig);

        // marker does not call addURL(URL), so it is evaluated before probe
        final List<PlainClassLoaderDetector> plainClassLoaderDetectors = new ArrayList<>();
        if (urlClassLoaderDetect.contains(URL_CLASS_LOADER_DETECT_MARKER)) {
            plainClassLoaderDetectors.add(new NestedJarClassLoaderMarker());
        }
        if (urlClassLoaderDetect.contains(URL_CLASS_LOADER_DETECT_PROBE)) {
            plainClassLoaderDetectors.add(new PluginJarProbe(urlClassLoaderHandler));
        }
        return new PluginClassInjector(bootstrapCore, bootstrapClassLoaderHandler, urlClassLoaderHandler, plainClassLoaderHandler,
                plainClassLoaderDetectors);
    }

    public PluginClassInjector(BootstrapCore bootstrapCore,
                               ClassInjector bootstrapClassInjector,
                               ClassInjector urlClassLoaderInjector,
                               ClassInjector plainClassLoaderInjector) {
        this(bootstrapCore, bootstrapClassInjector, urlClassLoaderInjector, plainClassLoaderInjector,
                Collections.<PlainClassLoaderDetector>emptyList());
    }

    public PluginClassInjector(BootstrapCore bootstrapCore,
                               ClassInjector bootstrapClassInjector,
                               ClassInjector urlClassLoaderInjector,
                               ClassInjector plainClassLoaderInjector,
                               List<PlainClassLoaderDetector> plainClassLoaderDetectors) {
        this.bootstrapCore = Objects.requireNonNull(bootstrapCore, "bootstrapCore");
        this.bootstrapClassLoaderHandler = Objects.requireNonNull(bootstrapClassInjector, "bootstrapClassInjector");
        this.urlClassLoaderHandler = Objects.requireNonNull(urlClassLoaderInjector, "urlClassLoaderInjector");
        this.plainClassLoaderHandler = Objects.requireNonNull(plainClassLoaderInjector, "plainClassLoaderInjector");
        this.plainClassLoaderDetectors = Objects.requireNonNull(plainClassLoaderDetectors, "plainClassLoaderDetectors");
    }

    private boolean isUrlClassLoader(ClassLoader classLoader) {
        if (!(classLoader instanceof URLClassLoader)) {
            return false;
        }
        final Boolean cached = urlClassLoaderCache.get(classLoader);
        if (cached != null) {
            return cached;
        }
        // An exception is not cached. Only a definite result selects the handler.
        final boolean urlClassLoader = checkUrlClassLoader((URLClassLoader) classLoader);
        final Boolean old = urlClassLoaderCache.putIfAbsent(classLoader, urlClassLoader);
        if (old != null) {
            return old;
        }
        return urlClassLoader;
    }

    private boolean checkUrlClassLoader(URLClassLoader classLoader) {
        for (PlainClassLoaderDetector detector : plainClassLoaderDetectors) {
            if (detector.isPlainClassLoader(classLoader)) {
                logger.info("Define plugin classes directly. detector:{} classLoader:{}", detector, classLoader);
                return false;
            }
        }
        return true;
    }

    @Override
    public <T> Class<? extends T> injectClass(ClassLoader classLoader, String className) {
        try {
            if (bootstrapCore.isBootstrapPackage(className)) {
                return bootstrapCore.loadClass(className);
            }

            if (bootstrapClassLoader == classLoader) {
                return bootstrapClassLoaderHandler.injectClass(null, className);
            } else if (isUrlClassLoader(classLoader)) {
                return urlClassLoaderHandler.injectClass(classLoader, className);
            } else {
                return plainClassLoaderHandler.injectClass(classLoader, className);
            }
        } catch (Throwable e) {
            // fixed for LinkageError
            logger.warn("Failed to load plugin class {} with classLoader {}", className, classLoader, e);
            throw new PinpointException("Failed to load plugin class " + className + " with classLoader " + classLoader, e);
        }
    }

    @Override
    public InputStream getResourceAsStream(ClassLoader targetClassLoader, String internalName) {
        try {
            if (bootstrapCore.isBootstrapPackageByInternalName(internalName)) {
                return bootstrapCore.openStream(internalName);
            }
            if (targetClassLoader == null) {
                return bootstrapClassLoaderHandler.getResourceAsStream(null, internalName);
            } else if (isUrlClassLoader(targetClassLoader)) {
                return urlClassLoaderHandler.getResourceAsStream(targetClassLoader, internalName);
            } else {
                return plainClassLoaderHandler.getResourceAsStream(targetClassLoader, internalName);
            }
        } catch (Throwable e) {
             logger.warn("Failed to load plugin resource as stream {} with classLoader {}", internalName, targetClassLoader, e);
            return null;
        }
    }
}