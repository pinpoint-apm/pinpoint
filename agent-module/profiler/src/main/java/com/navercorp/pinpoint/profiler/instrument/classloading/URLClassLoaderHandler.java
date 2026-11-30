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
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Enumeration;
import java.util.Objects;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * @author Woonduk Kang(emeroad)
 * @author jaehong.kim
 */
public class URLClassLoaderHandler implements ClassInjector {

    private final Logger logger = LogManager.getLogger(this.getClass());
    private final boolean isDebug = logger.isDebugEnabled();

    private static final Method ADD_URL;

    static {
        try {
            ADD_URL = URLClassLoader.class.getDeclaredMethod("addURL", URL.class);
            ADD_URL.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot access URLClassLoader.addURL(URL)", e);
        }
    }

    private static final String CLASS_EXTENSION = ".class";
    private static final String NO_PROBE_RESOURCE = "";

    private final PluginConfig pluginConfig;

    private volatile String probeResourceName;

    public URLClassLoaderHandler(PluginConfig pluginConfig) {
        this.pluginConfig = Objects.requireNonNull(pluginConfig, "pluginConfig");
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Class<? extends T> injectClass(ClassLoader classLoader, String className) {
        try {
            if (classLoader instanceof URLClassLoader) {
                final URLClassLoader urlClassLoader = (URLClassLoader) classLoader;
                addPluginURLIfAbsent(urlClassLoader);
                return (Class<T>) urlClassLoader.loadClass(className);
            }
        } catch (ReflectiveOperationException e) {
            logger.warn("Failed to load plugin class {} with classLoader {}", className, classLoader, e);
            throw new PinpointException("Failed to load plugin class " + className + " with classLoader " + classLoader, e);
        }
        throw new PinpointException("invalid ClassLoader");
    }

    @Override
    public InputStream getResourceAsStream(ClassLoader targetClassLoader, String internalName) {
        try {
            if (targetClassLoader instanceof URLClassLoader) {
                final URLClassLoader urlClassLoader = (URLClassLoader) targetClassLoader;
                addPluginURLIfAbsent(urlClassLoader);
                return targetClassLoader.getResourceAsStream(internalName);
            }
        } catch (ReflectiveOperationException e) {
            logger.warn("Failed to load plugin resource as stream {} with classLoader {}", internalName, targetClassLoader, e);
            return null;
        }
        return null;
    }

    /**
     * Adds the plugin jar to the class loader and checks that the class loader really searches it.
     * Some URLClassLoader subclasses only search the URLs given at construction and ignore addURL(URL).
     * e.g. the executable jar class loader of Spring Boot 4.2+
     *
     * @return false if a class of the plugin jar is not found in the plugin jar by the class loader after addURL(URL)
     */
    public boolean isPluginJarSearchable(URLClassLoader classLoader) {
        final String resourceName = getProbeResourceName();
        if (NO_PROBE_RESOURCE.equals(resourceName)) {
            return true;
        }
        try {
            addPluginURLIfAbsent(classLoader);
        } catch (ReflectiveOperationException e) {
            throw new PinpointException("Failed to add plugin jar " + pluginConfig.getPluginJarURLExternalForm() + " to classLoader " + classLoader, e);
        }
        // findResources() does not delegate to the parent.
        // The plugin jar is added last, so a resource of the same name in another jar is found first.
        final Enumeration<URL> resources;
        try {
            resources = classLoader.findResources(resourceName);
        } catch (IOException e) {
            throw new PinpointException("Failed to find plugin resource " + resourceName + " with classLoader " + classLoader, e);
        }
        if (resources == null) {
            return false;
        }
        while (resources.hasMoreElements()) {
            if (isPluginJarResource(resources.nextElement())) {
                return true;
            }
        }
        return false;
    }

    // Only a resource that comes from the plugin jar shows that the class loader searches the plugin jar.
    private boolean isPluginJarResource(URL resource) {
        if (resource == null) {
            return false;
        }
        final String pluginJarPath = pluginConfig.getPluginURL().getPath();
        return resource.toExternalForm().contains(pluginJarPath);
    }

    private String getProbeResourceName() {
        final String resourceName = this.probeResourceName;
        if (resourceName != null) {
            return resourceName;
        }
        final String newResourceName = findProbeResourceName();
        this.probeResourceName = newResourceName;
        return newResourceName;
    }

    private String findProbeResourceName() {
        final JarFile jarFile = pluginConfig.getPluginJarFile();
        if (jarFile == null) {
            return NO_PROBE_RESOURCE;
        }
        final Enumeration<JarEntry> entries = jarFile.entries();
        if (entries == null) {
            return NO_PROBE_RESOURCE;
        }
        while (entries.hasMoreElements()) {
            final JarEntry entry = entries.nextElement();
            final String name = entry.getName();
            if (isProbeResource(name)) {
                return name;
            }
        }
        return NO_PROBE_RESOURCE;
    }

    private boolean isProbeResource(String name) {
        if (!name.endsWith(CLASS_EXTENSION)) {
            return false;
        }
        if (name.startsWith("META-INF/")) {
            return false;
        }
        if (name.endsWith("module-info.class") || name.endsWith("package-info.class")) {
            return false;
        }
        return true;
    }

    private void addPluginURLIfAbsent(URLClassLoader classLoader) throws ReflectiveOperationException {
        final URL[] urls = classLoader.getURLs();
        if (urls != null) {
            final boolean hasPluginJar = hasPluginJar(urls);
            if (!hasPluginJar) {
                if (isDebug) {
                    logger.debug("add Jar:{}", pluginConfig.getPluginJarURLExternalForm());
                }
                ADD_URL.invoke(classLoader, pluginConfig.getPluginURL());
            }
        }
    }

    private boolean hasPluginJar(URL[] urls) {
        for (URL url : urls) {
            // if (url.equals(pluginJarURL)) { fix very slow
            // http://michaelscharf.blogspot.com/2006/11/javaneturlequals-and-hashcode-make.html
            final String externalForm = url.toExternalForm();
            if (pluginConfig.getPluginJarURLExternalForm().equals(externalForm)) {
                return true;
            }
        }
        return false;
    }
}
