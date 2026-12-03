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
import com.navercorp.pinpoint.profiler.instrument.InstrumentEngine;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureInterceptor;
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
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
    public void onlyActiveBootNestedLoaderUsesPlainHandler() throws Exception {
        try (URLClassLoader ordinary = new URLClassLoader(new URL[0], null);
             URLClassLoader olderBoot = bootLoader(false);
             URLClassLoader inactiveBoot = bootLoader(true);
             URLClassLoader activeBoot = (URLClassLoader) inactiveBoot.getClass().getConstructor().newInstance()) {
            Field optimization = activeBoot.getClass().getDeclaredField("nestedOnlyOptimizedLoader");
            optimization.setAccessible(true);
            optimization.set(activeBoot, new Object());

            assertHandler(ordinary, false);
            assertHandler(olderBoot, false);
            assertHandler(inactiveBoot, false);
            assertHandler(activeBoot, true);
            assertHandler(inactiveBoot, false);
        }
    }

    private static URLClassLoader bootLoader(boolean hasNestedLoaderField) throws ReflectiveOperationException {
        String name = "org/springframework/boot/loader/net/protocol/jar/JarUrlClassLoader";
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, name, null, "java/net/URLClassLoader", null);
        if (hasNestedLoaderField) {
            writer.visitField(Opcodes.ACC_PRIVATE, "nestedOnlyOptimizedLoader", "Ljava/lang/Object;", null, null).visitEnd();
        }
        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitInsn(Opcodes.ICONST_0);
        constructor.visitTypeInsn(Opcodes.ANEWARRAY, "java/net/URL");
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/net/URLClassLoader", "<init>", "([Ljava/net/URL;)V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();
        writer.visitEnd();
        byte[] classBytes = writer.toByteArray();
        class FixtureLoader extends ClassLoader {
            Class<?> defineFixture() {
                return defineClass(name.replace('/', '.'), classBytes, 0, classBytes.length);
            }
        }
        return (URLClassLoader) new FixtureLoader().defineFixture().getConstructor().newInstance();
    }

    private static void assertHandler(ClassLoader loader, boolean usePlainHandler) {
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);
        ClassInjector injector = new PluginClassInjector(new BootstrapCore(Collections.emptyList()), mock(ClassInjector.class), url, plain, new BootNestedLoaderUrlInjectionPolicy());
        injector.injectClass(loader, "example.Plugin");
        injector.getResourceAsStream(loader, "example/Plugin.class");

        ClassInjector expected = usePlainHandler ? plain : url;
        verify(expected).injectClass(loader, "example.Plugin");
        verify(expected).getResourceAsStream(loader, "example/Plugin.class");
        verifyNoInteractions(usePlainHandler ? url : plain);
    }

    @Test
    public void testInjectClass_bootstrap() {
        BootstrapCore bootstrapCore = new BootstrapCore(Collections.emptyList());
        ClassInjector boot = mock(ClassInjector.class);
        ClassInjector url = mock(ClassInjector.class);
        ClassInjector plain = mock(ClassInjector.class);

        ClassInjector injector = new PluginClassInjector(bootstrapCore, boot, url, plain, new BootNestedLoaderUrlInjectionPolicy());
        ClassLoader booptstrapCl = Object.class.getClassLoader();
        injector.injectClass(booptstrapCl, "java.lang.String");
        injector.injectClass(this.getClass().getClassLoader(), "Test");

        verify(boot).injectClass(booptstrapCl, "java.lang.String");
        verify(boot, never()).injectClass(this.getClass().getClassLoader(), "Test");
    }

    @Test
    public void from_urlClassLoader() throws Exception {
        final PluginConfig pluginConfig = PluginJarFixture.newPluginConfig(PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES));
        final String className = FixtureInterceptor.class.getName();

        // default: the plugin jar is added to the URLClassLoader
        final ClassInjector urlInjector = PluginClassInjector.from(pluginConfig, newInstrumentEngine(), new BootstrapCore(Collections.emptyList()));
        try (URLClassLoader target = new URLClassLoader(new URL[0], null)) {
            final Class<?> clazz = urlInjector.injectClass(target, className);
            Assertions.assertSame(target, clazz.getClassLoader());
        }

        // option: the URLClassLoader is handled by the plugin class loader
        final ClassInjector pluginClassLoaderInjector = PluginClassInjector.from(pluginConfig, newInstrumentEngine(), new BootstrapCore(Collections.emptyList()), false, true);
        try (URLClassLoader target = new URLClassLoader(new URL[0], null)) {
            final Class<?> clazz = pluginClassLoaderInjector.injectClass(target, className);
            Assertions.assertTrue(clazz.getClassLoader() instanceof PluginClassLoader);
            Assertions.assertSame(target, clazz.getClassLoader().getParent());
            Assertions.assertEquals(0, target.getURLs().length);
        }
    }

    @Test
    public void from_plainClassLoader() throws Exception {
        final PluginConfig pluginConfig = PluginJarFixture.newPluginConfig(PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES));
        final String className = FixtureInterceptor.class.getName();

        // default: the plugin classes are defined into the class loader
        final ClassInjector plainInjector = PluginClassInjector.from(pluginConfig, newInstrumentEngine(), new BootstrapCore(Collections.emptyList()));
        final ClassLoader plainTarget = new ClassLoader(this.getClass().getClassLoader().getParent()) {
        };
        final Class<?> plainClass = plainInjector.injectClass(plainTarget, className);
        Assertions.assertSame(plainTarget, plainClass.getClassLoader());

        // option: the class loader is handled by the plugin class loader
        final ClassInjector pluginClassLoaderInjector = PluginClassInjector.from(pluginConfig, newInstrumentEngine(), new BootstrapCore(Collections.emptyList()), false, true);
        final ClassLoader target = new ClassLoader(this.getClass().getClassLoader().getParent()) {
        };
        final Class<?> clazz = pluginClassLoaderInjector.injectClass(target, className);
        Assertions.assertTrue(clazz.getClassLoader() instanceof PluginClassLoader);
        Assertions.assertSame(target, clazz.getClassLoader().getParent());
    }

    @Test
    public void bootNestedLoaderUsesItsOwnHandler() throws Exception {
        try (URLClassLoader ordinary = new URLClassLoader(new URL[0], null);
             URLClassLoader activeBoot = bootLoader(true)) {
            Field optimization = activeBoot.getClass().getDeclaredField("nestedOnlyOptimizedLoader");
            optimization.setAccessible(true);
            optimization.set(activeBoot, new Object());
            final ClassLoader plainLoader = new ClassLoader(null) {
            };

            ClassInjector url = mock(ClassInjector.class);
            ClassInjector plain = mock(ClassInjector.class);
            ClassInjector bootNested = mock(ClassInjector.class);
            ClassInjector injector = new PluginClassInjector(new BootstrapCore(Collections.emptyList()), mock(ClassInjector.class), url, plain, new BootNestedLoaderUrlInjectionPolicy(), bootNested);

            injector.injectClass(activeBoot, "example.Plugin");
            injector.getResourceAsStream(activeBoot, "example/Plugin.class");
            verify(bootNested).injectClass(activeBoot, "example.Plugin");
            verify(bootNested).getResourceAsStream(activeBoot, "example/Plugin.class");
            verifyNoInteractions(url, plain);

            injector.injectClass(ordinary, "example.Plugin");
            verify(url).injectClass(ordinary, "example.Plugin");

            injector.injectClass(plainLoader, "example.Plugin");
            verify(plain).injectClass(plainLoader, "example.Plugin");

            // The plugin class loader is passed as the target class loader by an interceptor factory.
            final ClassLoader pluginClassLoader = new PluginClassLoader(activeBoot, defineClass);
            injector.injectClass(pluginClassLoader, "example.Helper");
            verify(bootNested).injectClass(pluginClassLoader, "example.Helper");
            verify(plain, never()).injectClass(pluginClassLoader, "example.Helper");
        }
    }

    @Test
    public void from_springBootNestedLoader() throws Exception {
        final PluginConfig pluginConfig = PluginJarFixture.newPluginConfig(PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES));
        final String className = FixtureInterceptor.class.getName();

        // default(plain): the plugin classes are defined into the Spring Boot nested-only loader
        final ClassInjector plainInjector = PluginClassInjector.from(pluginConfig, newInstrumentEngine(), new BootstrapCore(Collections.emptyList()));
        try (URLClassLoader activeBoot = activeBootLoader()) {
            final Class<?> clazz = plainInjector.injectClass(activeBoot, className);
            Assertions.assertSame(activeBoot, clazz.getClassLoader());
            Assertions.assertNull(PluginClassLoaderRegistry.find(activeBoot));
        }

        // plugin: the Spring Boot nested-only loader is handled by the plugin class loader
        final ClassInjector pluginInjector = PluginClassInjector.from(pluginConfig, newInstrumentEngine(), new BootstrapCore(Collections.emptyList()), true, false);
        try (URLClassLoader activeBoot = activeBootLoader()) {
            final Class<?> clazz = pluginInjector.injectClass(activeBoot, className);
            Assertions.assertTrue(clazz.getClassLoader() instanceof PluginClassLoader);
            Assertions.assertSame(activeBoot, clazz.getClassLoader().getParent());
        }
        // plugin: the other class loaders are handled as before
        try (URLClassLoader target = new URLClassLoader(new URL[0], null)) {
            final Class<?> clazz = pluginInjector.injectClass(target, className);
            Assertions.assertSame(target, clazz.getClassLoader());
            Assertions.assertEquals(1, target.getURLs().length);
        }

        // The option for every class loader takes precedence.
        final ClassInjector allInjector = PluginClassInjector.from(pluginConfig, newInstrumentEngine(), new BootstrapCore(Collections.emptyList()), false, true);
        try (URLClassLoader activeBoot = activeBootLoader()) {
            final Class<?> clazz = allInjector.injectClass(activeBoot, className);
            Assertions.assertTrue(clazz.getClassLoader() instanceof PluginClassLoader);
        }
    }

    private static URLClassLoader activeBootLoader() throws ReflectiveOperationException {
        final URLClassLoader activeBoot = bootLoader(true);
        final Field optimization = activeBoot.getClass().getDeclaredField("nestedOnlyOptimizedLoader");
        optimization.setAccessible(true);
        optimization.set(activeBoot, new Object());
        return activeBoot;
    }

    private InstrumentEngine newInstrumentEngine() {
        final InstrumentEngine instrumentEngine = mock(InstrumentEngine.class);
        when(instrumentEngine.getDefineClass()).thenReturn(defineClass);
        return instrumentEngine;
    }

}
