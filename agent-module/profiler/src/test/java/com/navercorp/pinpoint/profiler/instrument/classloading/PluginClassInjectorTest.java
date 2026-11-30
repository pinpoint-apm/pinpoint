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

import com.navercorp.pinpoint.bootstrap.classloader.PinpointClassLoaderFactory;
import com.navercorp.pinpoint.common.util.ClassLoaderUtils;
import com.navercorp.pinpoint.common.util.CodeSourceUtils;
import com.navercorp.pinpoint.profiler.plugin.JarPlugin;
import com.navercorp.pinpoint.profiler.plugin.Plugin;
import com.navercorp.pinpoint.profiler.plugin.PluginConfig;
import com.navercorp.pinpoint.profiler.plugin.PluginJar;
import com.navercorp.pinpoint.profiler.plugin.PluginPackageClassRequirementFilter;
import com.navercorp.pinpoint.profiler.plugin.PluginPackageFilter;
import org.apache.commons.lang3.CharUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * @author Woonduk Kang(emeroad)
 */
public class PluginClassInjectorTest {

    public static final String CONTEXT_TYPE_MATCH_CLASS_LOADER = "org.springframework.context.support.ContextTypeMatchClassLoader";

    private final Logger logger = LogManager.getLogger(this.getClass());

    private static final List<String> COMMONS_LANG = Collections.singletonList(CharUtils.class.getPackage().getName());

    private final DefineClass defineClass = DefineClassFactory.getDefineClass();

    @Test
    public void testInjectClass() throws Exception {
        String className = CharUtils.class.getName();
        final Plugin<?> plugin = getMockPlugin(className);

        final ClassLoader contextTypeMatchClassLoader = createContextTypeMatchClassLoader(new URL[]{plugin.getURL()});

        final PluginPackageFilter pluginPackageFilter = new PluginPackageFilter(COMMONS_LANG);
        final PluginPackageClassRequirementFilter pluginPackageRequirementFilter = new PluginPackageClassRequirementFilter(Collections.emptyList());
        PluginConfig pluginConfig = new PluginConfig(plugin, pluginPackageFilter, pluginPackageRequirementFilter);
        logger.debug("pluginConfig:{}", pluginConfig);

        ClassInjector injector = new PlainClassLoaderHandler(defineClass, pluginConfig);
        final Class<?> commonsLangClass = injector.injectClass(contextTypeMatchClassLoader, className);

        logger.debug("ClassLoader:{}", commonsLangClass.getClassLoader());
        Assertions.assertEquals(commonsLangClass.getName(), className, "check className");
        Assertions.assertEquals(commonsLangClass.getClassLoader().getClass().getName(), CONTEXT_TYPE_MATCH_CLASS_LOADER, "check ClassLoader");

    }

    private ClassLoader createContextTypeMatchClassLoader(URL[] urlArray) {
        try {
            final ClassLoader classLoader = this.getClass().getClassLoader();
            final Class<ClassLoader> aClass = (Class<ClassLoader>) classLoader.loadClass(CONTEXT_TYPE_MATCH_CLASS_LOADER);
            final Constructor<ClassLoader> constructor = aClass.getConstructor(ClassLoader.class);
            constructor.setAccessible(true);

            List<String> lib = COMMONS_LANG;
            ClassLoader systemClassLoader = ClassLoader.getSystemClassLoader();
            String className = this.getClass().getName();
            ClassLoader testClassLoader = PinpointClassLoaderFactory.createClassLoader(className, urlArray, systemClassLoader, lib);

            final ClassLoader contextTypeMatchClassLoader = constructor.newInstance(testClassLoader);

            logger.debug("cl:{}", contextTypeMatchClassLoader);

//        final Method excludePackage = aClass.getMethod("excludePackage", String.class);
//        ReflectionUtils.invokeMethod(excludePackage, contextTypeMatchClassLoader, "org.slf4j");


            return contextTypeMatchClassLoader;
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }


    private Plugin<?> getMockPlugin(String className) throws Exception {
        ClassLoader cl = ClassLoaderUtils.getDefaultClassLoader();
        Class<?> clazz = null;
        try {
            clazz = cl.loadClass(className);
        } catch (ClassNotFoundException ex) {
            throw new RuntimeException(className + " class not found. Caused by:" + ex.getMessage(), ex);
        }
        return getMockPlugin(clazz);
    }

    private Plugin<?> getMockPlugin(Class<?> clazz) throws Exception {

        final URL location = CodeSourceUtils.getCodeLocation(clazz);
        URI uri = location.toURI();
        logger.debug("url:{}", location);
        PluginJar pluginJar = PluginJar.fromFilePath(Paths.get(uri));
        return new JarPlugin<>(pluginJar, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }

    @Test
    public void testInjectClass_bootstrap() {
        BootstrapCore bootstrapCore = new BootstrapCore(Collections.emptyList());
        ClassInjector boot = mock(ClassInjector.class);
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);

        ClassInjector injector = new PluginClassInjector(bootstrapCore, boot, url, plain);
        ClassLoader booptstrapCl = Object.class.getClassLoader();
        injector.injectClass(booptstrapCl, "java.lang.String");
        injector.injectClass(this.getClass().getClassLoader(), "Test");

        verify(boot).injectClass(booptstrapCl, "java.lang.String");
        verify(boot, never()).injectClass(this.getClass().getClassLoader(), "Test");
    }

    @Test
    public void testInjectClass_urlClassLoader() {
        ClassInjector boot = mock(ClassInjector.class);
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);
        CountingDetector detector = new CountingDetector(false);

        ClassInjector injector = newInjector(boot, url, plain, detector);
        URLClassLoader classLoader = new URLClassLoader(new URL[0], null);
        injector.injectClass(classLoader, "Test");
        injector.getResourceAsStream(classLoader, "Test");

        verify(url).injectClass(classLoader, "Test");
        verify(url).getResourceAsStream(classLoader, "Test");
        verify(plain, never()).injectClass(classLoader, "Test");
        verify(plain, never()).getResourceAsStream(classLoader, "Test");
        Assertions.assertEquals(1, detector.getCount());
    }

    @Test
    public void testInjectClass_urlClassLoader_plain() {
        ClassInjector boot = mock(ClassInjector.class);
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);
        CountingDetector detector = new CountingDetector(true);

        ClassInjector injector = newInjector(boot, url, plain, detector);
        URLClassLoader classLoader = new URLClassLoader(new URL[0], null);
        // the resource is read first
        injector.getResourceAsStream(classLoader, "Test");
        injector.injectClass(classLoader, "Test");
        injector.injectClass(classLoader, "Test");

        verify(plain).getResourceAsStream(classLoader, "Test");
        verify(plain, times(2)).injectClass(classLoader, "Test");
        verify(url, never()).injectClass(classLoader, "Test");
        verify(url, never()).getResourceAsStream(classLoader, "Test");
        // the selected handler is not changed
        Assertions.assertEquals(1, detector.getCount());
    }

    @Test
    public void testInjectClass_urlClassLoader_checkedPerClassLoader() {
        ClassInjector boot = mock(ClassInjector.class);
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);
        final URLClassLoader plainClassLoader = new IgnoreAddUrlClassLoader();
        final AtomicInteger count = new AtomicInteger();
        PlainClassLoaderDetector detector = new PlainClassLoaderDetector() {
            @Override
            public boolean isPlainClassLoader(URLClassLoader classLoader) {
                count.incrementAndGet();
                return classLoader == plainClassLoader;
            }
        };

        ClassInjector injector = newInjector(boot, url, plain, detector);
        URLClassLoader urlClassLoader = new URLClassLoader(new URL[0], null);
        injector.injectClass(plainClassLoader, "Test");
        injector.injectClass(urlClassLoader, "Test");

        verify(plain).injectClass(plainClassLoader, "Test");
        verify(url).injectClass(urlClassLoader, "Test");
        Assertions.assertEquals(2, count.get());
    }

    @Test
    public void testInjectClass_urlClassLoader_detectFailure() {
        ClassInjector boot = mock(ClassInjector.class);
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);
        final AtomicInteger count = new AtomicInteger();
        PlainClassLoaderDetector detector = new PlainClassLoaderDetector() {
            @Override
            public boolean isPlainClassLoader(URLClassLoader classLoader) {
                if (count.incrementAndGet() == 1) {
                    throw new IllegalStateException("classLoader stopped");
                }
                return false;
            }
        };

        ClassInjector injector = newInjector(boot, url, plain, detector);
        URLClassLoader classLoader = new URLClassLoader(new URL[0], null);
        Assertions.assertThrows(RuntimeException.class, () -> {
            injector.injectClass(classLoader, "Test");
        });
        // a failed detection does not select the plain handler
        injector.injectClass(classLoader, "Test");

        verify(url).injectClass(classLoader, "Test");
        verify(plain, never()).injectClass(classLoader, "Test");
        Assertions.assertEquals(2, count.get());
    }

    @Test
    public void testInjectClass_urlClassLoader_detectorOrder() {
        ClassInjector boot = mock(ClassInjector.class);
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);
        final URLClassLoader marked = new IgnoreAddUrlClassLoader();
        PlainClassLoaderDetector marker = new PlainClassLoaderDetector() {
            @Override
            public boolean isPlainClassLoader(URLClassLoader classLoader) {
                return classLoader == marked;
            }
        };
        CountingDetector probe = new CountingDetector(false);

        ClassInjector injector = newInjector(boot, url, plain, marker, probe);
        URLClassLoader other = new URLClassLoader(new URL[0], null);
        injector.getResourceAsStream(marked, "Test");
        injector.injectClass(marked, "Test");
        injector.injectClass(other, "Test");

        verify(plain).getResourceAsStream(marked, "Test");
        verify(plain).injectClass(marked, "Test");
        verify(url).injectClass(other, "Test");
        // the next detector is not called for the class loader detected by the first one
        Assertions.assertEquals(1, probe.getCount());
    }

    @Test
    public void testIsPluginJarSearchable() throws Exception {
        final Plugin<?> plugin = getMockPlugin(CharUtils.class.getName());
        final PluginPackageFilter pluginPackageFilter = new PluginPackageFilter(COMMONS_LANG);
        final PluginPackageClassRequirementFilter pluginPackageRequirementFilter = new PluginPackageClassRequirementFilter(Collections.emptyList());
        PluginConfig pluginConfig = new PluginConfig(plugin, pluginPackageFilter, pluginPackageRequirementFilter);

        URLClassLoaderHandler handler = new URLClassLoaderHandler(pluginConfig);
        PlainClassLoaderDetector probe = new PluginJarProbe(handler);

        URLClassLoader searchable = new URLClassLoader(new URL[0], null);
        Assertions.assertTrue(handler.isPluginJarSearchable(searchable));
        Assertions.assertFalse(probe.isPlainClassLoader(searchable));
        Assertions.assertEquals(1, searchable.getURLs().length);
        Class<?> clazz = handler.injectClass(searchable, CharUtils.class.getName());
        Assertions.assertSame(searchable, clazz.getClassLoader());

        URLClassLoader notSearchable = new IgnoreAddUrlClassLoader();
        Assertions.assertFalse(handler.isPluginJarSearchable(notSearchable));
        Assertions.assertTrue(probe.isPlainClassLoader(notSearchable));
        // addURL() is not undone
        Assertions.assertEquals(1, notSearchable.getURLs().length);
    }

    @Test
    public void testIsPluginJarSearchable_sameResourceInOtherJar() throws Exception {
        final Plugin<?> plugin = getMockPlugin(CharUtils.class.getName());
        final PluginPackageFilter pluginPackageFilter = new PluginPackageFilter(COMMONS_LANG);
        final PluginPackageClassRequirementFilter pluginPackageRequirementFilter = new PluginPackageClassRequirementFilter(Collections.emptyList());
        PluginConfig pluginConfig = new PluginConfig(plugin, pluginPackageFilter, pluginPackageRequirementFilter);

        URLClassLoaderHandler handler = new URLClassLoaderHandler(pluginConfig);

        // the application has a jar that contains the same resources as the plugin jar
        final Path otherJar = Files.createTempFile("other", ".jar");
        try {
            Files.copy(Paths.get(plugin.getURL().toURI()), otherJar, StandardCopyOption.REPLACE_EXISTING);
            final URL otherJarUrl = otherJar.toUri().toURL();
            final String resourceName = CharUtils.class.getName().replace('.', '/') + ".class";

            try (URLClassLoader notSearchable = new IgnoreAddUrlClassLoader(otherJarUrl)) {
                // the resource is found, but it does not come from the plugin jar
                Assertions.assertNotNull(notSearchable.findResource(resourceName));
                Assertions.assertFalse(handler.isPluginJarSearchable(notSearchable));
            }

            try (URLClassLoader searchable = new URLClassLoader(new URL[]{otherJarUrl}, null)) {
                // the resource of the other jar is found first
                Assertions.assertTrue(searchable.findResource(resourceName).toExternalForm().contains(otherJarUrl.getPath()));
                Assertions.assertTrue(handler.isPluginJarSearchable(searchable));
            }
        } finally {
            Files.deleteIfExists(otherJar);
        }
    }

    private ClassInjector newInjector(ClassInjector boot, ClassInjector url, ClassInjector plain, PlainClassLoaderDetector... detectors) {
        BootstrapCore bootstrapCore = new BootstrapCore(Collections.emptyList());
        return new PluginClassInjector(bootstrapCore, boot, url, plain, Arrays.asList(detectors));
    }

    private static class CountingDetector implements PlainClassLoaderDetector {
        private final boolean plain;
        private final AtomicInteger count = new AtomicInteger();

        private CountingDetector(boolean plain) {
            this.plain = plain;
        }

        @Override
        public boolean isPlainClassLoader(URLClassLoader classLoader) {
            count.incrementAndGet();
            return plain;
        }

        public int getCount() {
            return count.get();
        }
    }

    /**
     * Searches only the URLs given at construction, like the executable jar class loader of Spring Boot 4.2+
     */
    private static class IgnoreAddUrlClassLoader extends URLClassLoader {

        private final URLClassLoader constructionUrls;

        private IgnoreAddUrlClassLoader(URL... urls) {
            super(urls, null);
            this.constructionUrls = new URLClassLoader(urls, null);
        }

        @Override
        public URL findResource(String name) {
            return constructionUrls.findResource(name);
        }

        @Override
        public Enumeration<URL> findResources(String name) throws IOException {
            return constructionUrls.findResources(name);
        }

        @Override
        public void close() throws IOException {
            constructionUrls.close();
            super.close();
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            throw new ClassNotFoundException(name);
        }
    }

}
