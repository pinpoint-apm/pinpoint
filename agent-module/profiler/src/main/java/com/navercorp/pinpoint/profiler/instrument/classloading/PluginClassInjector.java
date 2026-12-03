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

import com.navercorp.pinpoint.exception.PinpointException;
import com.navercorp.pinpoint.profiler.instrument.InstrumentEngine;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.net.URLClassLoader;
import java.util.Objects;

/**
 * @author Jongho Moon
 * @author jaehong.kim
 */
public class PluginClassInjector implements ClassInjector {
    private final Logger logger = LogManager.getLogger(PluginClassInjector.class);

    private final ClassLoader bootstrapClassLoader = Object.class.getClassLoader();

    private final BootstrapCore bootstrapCore;
    private final ClassInjector bootstrapClassLoaderHandler;
    private final ClassInjector urlClassLoaderHandler;
    private final ClassInjector plainClassLoaderHandler;
    private final UrlInjectionPolicy urlInjectionPolicy;
    // for the URLClassLoader that does not support the URL injection, and for the plugin class loader itself
    private final ClassInjector pluginClassLoaderHandler;

    public static PluginClassInjector from(PluginConfig pluginConfig, InstrumentEngine instrumentEngine, BootstrapCore bootstrapCore) {
        return from(pluginConfig, instrumentEngine, bootstrapCore, false, false);
    }

    /**
     * @param pluginClassLoaderForNested false: the Spring Boot nested-only loader is handled by the plain class loader handler.
     *                                   true: the Spring Boot nested-only loader is handled by the plugin class loader.
     * @param pluginClassLoaderForAll    true: every class loader except the bootstrap class loader is handled by the plugin class loader.
     */
    public static PluginClassInjector from(PluginConfig pluginConfig, InstrumentEngine instrumentEngine, BootstrapCore bootstrapCore,
                                           boolean pluginClassLoaderForNested, boolean pluginClassLoaderForAll) {
        Objects.requireNonNull(pluginConfig, "pluginConfig");

        ClassInjector bootstrapClassLoaderHandler = new BootstrapClassLoaderHandler(pluginConfig, instrumentEngine);
        final DefineClass defineClass = instrumentEngine.getDefineClass();
        UrlInjectionPolicy urlInjectionPolicy = new BootNestedLoaderUrlInjectionPolicy();
        if (pluginClassLoaderForAll) {
            final ClassInjector pluginClassLoaderHandler = new PluginClassLoaderHandler(defineClass, pluginConfig);
            return new PluginClassInjector(bootstrapCore, bootstrapClassLoaderHandler, pluginClassLoaderHandler, pluginClassLoaderHandler, urlInjectionPolicy, pluginClassLoaderHandler);
        }
        ClassInjector urlClassLoaderHandler = new URLClassLoaderHandler(pluginConfig);
        ClassInjector plainClassLoaderHandler = new PlainClassLoaderHandler(defineClass, pluginConfig);
        if (pluginClassLoaderForNested) {
            final ClassInjector pluginClassLoaderHandler = new PluginClassLoaderHandler(defineClass, pluginConfig);
            return new PluginClassInjector(bootstrapCore, bootstrapClassLoaderHandler, urlClassLoaderHandler, plainClassLoaderHandler, urlInjectionPolicy, pluginClassLoaderHandler);
        }
        return new PluginClassInjector(bootstrapCore, bootstrapClassLoaderHandler, urlClassLoaderHandler, plainClassLoaderHandler, urlInjectionPolicy);
    }

    public PluginClassInjector(BootstrapCore bootstrapCore,
                               ClassInjector bootstrapClassInjector,
                               ClassInjector urlClassLoaderInjector,
                               ClassInjector plainClassLoaderInjector,
                               UrlInjectionPolicy urlInjectionPolicy) {
        this(bootstrapCore, bootstrapClassInjector, urlClassLoaderInjector, plainClassLoaderInjector, urlInjectionPolicy, plainClassLoaderInjector);
    }

    public PluginClassInjector(BootstrapCore bootstrapCore,
                               ClassInjector bootstrapClassInjector,
                               ClassInjector urlClassLoaderInjector,
                               ClassInjector plainClassLoaderInjector,
                               UrlInjectionPolicy urlInjectionPolicy,
                               ClassInjector pluginClassLoaderInjector) {
        this.bootstrapCore = Objects.requireNonNull(bootstrapCore, "bootstrapCore");
        this.bootstrapClassLoaderHandler = Objects.requireNonNull(bootstrapClassInjector, "bootstrapClassInjector");
        this.urlClassLoaderHandler = Objects.requireNonNull(urlClassLoaderInjector, "urlClassLoaderInjector");
        this.plainClassLoaderHandler = Objects.requireNonNull(plainClassLoaderInjector, "plainClassLoaderInjector");
        this.urlInjectionPolicy = Objects.requireNonNull(urlInjectionPolicy, "urlInjectionPolicy");
        this.pluginClassLoaderHandler = Objects.requireNonNull(pluginClassLoaderInjector, "pluginClassLoaderInjector");
    }

    @Override
    public <T> Class<? extends T> injectClass(ClassLoader classLoader, String className) {
        try {
            if (bootstrapCore.isBootstrapPackage(className)) {
                return bootstrapCore.loadClass(className);
            }

            if (bootstrapClassLoader == classLoader) {
                return bootstrapClassLoaderHandler.injectClass(null, className);
            }
            return getHandler(classLoader).injectClass(classLoader, className);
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
            }
            return getHandler(targetClassLoader).getResourceAsStream(targetClassLoader, internalName);
        } catch (Throwable e) {
             logger.warn("Failed to load plugin resource as stream {} with classLoader {}", internalName, targetClassLoader, e);
            return null;
        }
    }

    private ClassInjector getHandler(ClassLoader classLoader) {
        if (classLoader instanceof PluginClassLoader) {
            // The class loader of an interceptor is passed as the target class loader. e.g. AnnotatedInterceptorFactory
            return pluginClassLoaderHandler;
        }
        if (classLoader instanceof URLClassLoader) {
            if (urlInjectionPolicy.supportsUrlInjection((URLClassLoader) classLoader)) {
                return urlClassLoaderHandler;
            }
            return pluginClassLoaderHandler;
        }
        return plainClassLoaderHandler;
    }
}
