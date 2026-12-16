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
import com.navercorp.pinpoint.exception.PinpointException;
import com.navercorp.pinpoint.profiler.instrument.classloading.PluginJarFixture.TargetClassLoader;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.library.FixtureLibrary;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.library.FixtureMissing;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspect;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureAspectHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureBrokenGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureGetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHelper;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureHolder;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureInterceptor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureReferenceAccessor;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureReferenceHolder;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureSetter;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureUnused;
import com.navercorp.pinpoint.profiler.instrument.classloading.pluginloader.plugin.FixtureViolationAspect;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.io.File;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarOutputStream;

/**
 * Loads the plugin classes by the PluginClassLoader of a target class loader.
 * The plugin jar is built from the fixture classes. The target class loader does not see them.
 *
 * @author jaehong.kim
 */
public class PluginClassLoaderHandlerTest {

    private static final String INTERCEPTOR = FixtureInterceptor.class.getName();

    private final DefineClass defineClass = DefineClassFactory.getDefineClass();

    @Test
    public void injectClass() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();

        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);

        // the plugin class is defined by the plugin class loader whose parent is the target class loader
        ClassLoader pluginClassLoader = interceptorClass.getClassLoader();
        Assertions.assertTrue(pluginClassLoader instanceof PluginClassLoader);
        Assertions.assertSame(target, pluginClassLoader.getParent());
        Assertions.assertNotSame(FixtureInterceptor.class, interceptorClass);
        // the target class loader does not see it
        Assertions.assertThrows(ClassNotFoundException.class, () -> target.loadClass(INTERCEPTOR));
        // the class of the target library and the other plugin class are resolved
        Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
        Assertions.assertSame(interceptorClass, injector.injectClass(target, INTERCEPTOR));
    }

    @Test
    public void injectClass_exposedClass() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();

        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);

        // the exposed classes are defined into the target class loader
        for (Class<?> exposed : new Class<?>[]{FixtureGetter.class, FixtureSetter.class, FixtureAccessor.class}) {
            Assertions.assertSame(target, target.loadClass(exposed.getName()).getClassLoader(), exposed.getName());
        }
        // the plugin class loader sees the same class
        Class<?> getterClass = (Class<?>) invoke(interceptorClass, "getterClass");
        Assertions.assertSame(target.loadClass(FixtureGetter.class.getName()), getterClass);
        Assertions.assertSame(getterClass, injector.injectClass(target, FixtureGetter.class.getName()));
        // the class that an interceptor refers to is not exposed
        Object holder = invoke(interceptorClass, "newHolder");
        Assertions.assertSame(interceptorClass.getClassLoader(), holder.getClass().getClassLoader());
        Assertions.assertEquals("constants-holder", holder.getClass().getMethod("value").invoke(holder));
        Assertions.assertThrows(ClassNotFoundException.class, () -> target.loadClass(FixtureHolder.class.getName()));
    }

    @Test
    public void injectClass_lazy() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();

        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);
        PluginClassLoader pluginClassLoader = (PluginClassLoader) interceptorClass.getClassLoader();

        Assertions.assertTrue(pluginClassLoader.isLoaded(INTERCEPTOR));
        // not loaded until it is used
        Assertions.assertFalse(pluginClassLoader.isLoaded(FixtureHelper.class.getName()));
        Assertions.assertFalse(pluginClassLoader.isLoaded(FixtureUnused.class.getName()));
        invoke(interceptorClass, "call");
        Assertions.assertTrue(pluginClassLoader.isLoaded(FixtureHelper.class.getName()));
        Assertions.assertFalse(pluginClassLoader.isLoaded(FixtureUnused.class.getName()));
    }

    @Test
    public void injectClass_codeSource() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);
        ClassInjector injector = newInjector(pluginJar);
        ClassLoader target = new TargetClassLoader();

        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);

        ProtectionDomain protectionDomain = interceptorClass.getProtectionDomain();
        URL location = protectionDomain.getCodeSource().getLocation();
        Assertions.assertEquals(pluginJar.toURI().toURL().toExternalForm(), location.toExternalForm());
        // The domain is bound to the plugin class loader, so the policy is consulted for its permissions.
        Assertions.assertSame(interceptorClass.getClassLoader(), protectionDomain.getClassLoader());
    }

    @Test
    public void injectClass_parentHasExposedClass() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader parent = new TargetClassLoader();
        ClassLoader child = new TargetClassLoader(parent);

        Class<?> parentInterceptorClass = injector.injectClass(parent, INTERCEPTOR);
        Class<?> childInterceptorClass = injector.injectClass(child, INTERCEPTOR);

        // the exposed class of the parent is shared
        Class<?> parentGetterClass = (Class<?>) invoke(parentInterceptorClass, "getterClass");
        Assertions.assertSame(parent, parentGetterClass.getClassLoader());
        Assertions.assertSame(parentGetterClass, invoke(childInterceptorClass, "getterClass"));
        // the other classes are defined for each target class loader
        Assertions.assertNotSame(parentInterceptorClass, childInterceptorClass);
        Assertions.assertSame(child, childInterceptorClass.getClassLoader().getParent());
    }

    @Test
    public void injectClass_childFirstTarget() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader parent = new TargetClassLoader();
        ClassLoader child = new ChildFirstTargetClassLoader(parent);
        // the parent and the child have the library class of their own
        Class<?> parentLibraryClass = parent.loadClass(FixtureLibrary.class.getName());
        Class<?> childLibraryClass = child.loadClass(FixtureLibrary.class.getName());
        Assertions.assertSame(parent, parentLibraryClass.getClassLoader());
        Assertions.assertSame(child, childLibraryClass.getClassLoader());

        Class<?> interceptorClass = injector.injectClass(child, INTERCEPTOR);

        // the plugin class loader follows the lookup order of the target class loader
        ClassLoader pluginClassLoader = interceptorClass.getClassLoader();
        Assertions.assertSame(child, pluginClassLoader.getParent());
        Assertions.assertSame(childLibraryClass, pluginClassLoader.loadClass(FixtureLibrary.class.getName()));
        Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
        // the exposed class is defined into the child
        Class<?> getterClass = (Class<?>) invoke(interceptorClass, "getterClass");
        Assertions.assertSame(child, getterClass.getClassLoader());
        Assertions.assertSame(getterClass, child.loadClass(FixtureGetter.class.getName()));
    }

    @Test
    public void injectClass_childFirstTarget_parentHasExposedClass() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader parent = new TargetClassLoader();
        ClassLoader child = new ChildFirstTargetClassLoader(parent);

        Class<?> parentInterceptorClass = injector.injectClass(parent, INTERCEPTOR);
        Class<?> childInterceptorClass = injector.injectClass(child, INTERCEPTOR);

        // the child does not have the exposed class, so the class of the parent is shared
        Class<?> parentGetterClass = (Class<?>) invoke(parentInterceptorClass, "getterClass");
        Assertions.assertSame(parent, parentGetterClass.getClassLoader());
        Assertions.assertSame(parentGetterClass, invoke(childInterceptorClass, "getterClass"));
        Assertions.assertSame(parentGetterClass, child.loadClass(FixtureGetter.class.getName()));
        Assertions.assertNotSame(parentInterceptorClass, childInterceptorClass);
        Assertions.assertSame(child, childInterceptorClass.getClassLoader().getParent());
    }

    @Test
    public void injectClass_parentIsUrlClassLoader() throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);
        ClassInjector injector = newInjector(pluginJar);
        // the parent has the plugin jar, as URLClassLoaderHandler adds it
        try (URLClassLoader parent = new URLClassLoader(new URL[]{pluginJar.toURI().toURL()}, null)) {
            ClassLoader child = new TargetClassLoader(parent);

            Class<?> interceptorClass = injector.injectClass(child, INTERCEPTOR);

            Assertions.assertSame(child, interceptorClass.getClassLoader().getParent());
            Class<?> getterClass = (Class<?>) invoke(interceptorClass, "getterClass");
            Assertions.assertSame(parent, getterClass.getClassLoader());
            Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
        }
    }

    @Test
    public void injectClass_urlClassLoader() throws Exception {
        ClassInjector injector = newInjector();
        // the handler does not depend on the type of the target class loader
        try (URLClassLoader target = new URLClassLoader(new URL[]{libraryUrl()}, null)) {
            Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);

            Assertions.assertSame(target, interceptorClass.getClassLoader().getParent());
            Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
            Class<?> getterClass = (Class<?>) invoke(interceptorClass, "getterClass");
            Assertions.assertSame(target, getterClass.getClassLoader());
        }
    }

    @Test
    public void injectClass_pluginClassLoaderAsTarget() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();
        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);
        ClassLoader pluginClassLoader = interceptorClass.getClassLoader();

        // the class loader of an interceptor is passed as the target class loader
        Class<?> helperClass = injector.injectClass(pluginClassLoader, FixtureHelper.class.getName());

        Assertions.assertSame(pluginClassLoader, helperClass.getClassLoader());
        Assertions.assertSame(helperClass, injector.injectClass(target, FixtureHelper.class.getName()));
        Assertions.assertNull(PluginClassLoaderRegistry.find(pluginClassLoader));
        Assertions.assertSame(pluginClassLoader, PluginClassLoaderRegistry.find(target));
    }

    @Test
    public void injectClass_definedFromOutside() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();
        ClassLoader pluginClassLoader = injector.injectClass(target, INTERCEPTOR).getClassLoader();

        // a class that is not in the plugin package is defined into the plugin class loader. e.g. the guarded interceptor
        String name = "com.navercorp.pinpoint.profiler.test.Generated$$1";
        ClassWriter classWriter = new ClassWriter(0);
        classWriter.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, name.replace('.', '/'), null, "java/lang/Object", null);
        classWriter.visitEnd();
        Class<?> generated = defineClass.defineClass(pluginClassLoader, name, classWriter.toByteArray());

        Assertions.assertSame(pluginClassLoader, generated.getClassLoader());
        Assertions.assertSame(generated, pluginClassLoader.loadClass(name));
    }

    @Test
    public void injectClass_brokenExposedClass() throws Exception {
        // FixtureBrokenGetter cannot be defined. Its super interface is not visible to the target class loader.
        List<Class<?>> classes = new ArrayList<>();
        for (Class<?> clazz : PluginJarFixture.PLUGIN_CLASSES) {
            classes.add(clazz);
        }
        classes.add(FixtureBrokenGetter.class);
        ClassInjector injector = newInjector(PluginJarFixture.newPluginJar(classes.toArray(new Class<?>[0])));
        ClassLoader target = new TargetClassLoader();

        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);

        // the other exposed classes are defined
        Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
        Assertions.assertSame(target, target.loadClass(FixtureGetter.class.getName()).getClassLoader());
        Assertions.assertSame(target, target.loadClass(FixtureAccessor.class.getName()).getClassLoader());
        Assertions.assertThrows(ClassNotFoundException.class, () -> target.loadClass(FixtureBrokenGetter.class.getName()));
    }

    @Test
    public void injectClass_exposeAll() throws Exception {
        // The plugin jar cannot be analyzed, so its classes are defined into the target class loader.
        File pluginJar = PluginJarFixture.newTempJar();
        try (JarOutputStream jar = PluginJarFixture.newJarOutputStream(pluginJar)) {
            for (Class<?> clazz : PluginJarFixture.PLUGIN_CLASSES) {
                PluginJarFixture.addEntry(jar, PluginJarFixture.toEntryName(clazz), PluginJarFixture.readClass(clazz));
            }
            PluginJarFixture.addEntry(jar, "invalid/Invalid.class", new byte[]{1, 2, 3, 4});
        }
        ClassInjector injector = newInjector(pluginJar);
        ClassLoader target = new TargetClassLoader();

        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);

        Assertions.assertSame(target, interceptorClass.getClassLoader());
        Assertions.assertSame(target, target.loadClass(FixtureHelper.class.getName()).getClassLoader());
        Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
    }

    @Test
    public void injectClass_concurrent() throws Exception {
        final ClassInjector injector = newInjector();
        final ClassLoader target = new TargetClassLoader();
        final int threadCount = 8;
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        try {
            List<Future<Class<?>>> futures = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                futures.add(executor.submit(new Callable<Class<?>>() {
                    @Override
                    public Class<?> call() throws Exception {
                        start.await();
                        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);
                        invoke(interceptorClass, "call");
                        return interceptorClass;
                    }
                }));
            }
            start.countDown();

            Class<?> first = futures.get(0).get(30, TimeUnit.SECONDS);
            for (Future<Class<?>> future : futures) {
                // one plugin class loader and one class
                Assertions.assertSame(first, future.get(30, TimeUnit.SECONDS));
            }
            Assertions.assertSame(first.getClassLoader(), PluginClassLoaderRegistry.find(target));
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * A class transformation runs inside the lock of the target class loader,
     * and a plugin class resolves a class through the plugin class loader and the target class loader at runtime.
     */
    @Test
    public void loadClass_noDeadlock() throws Exception {
        ClassInjector injector = newInjector();
        // not parallel capable. loadClass() is synchronized on the class loader
        final ClassLoader target = new TargetClassLoader();
        final ClassLoader pluginClassLoader = injector.injectClass(target, INTERCEPTOR).getClassLoader();
        final String className = FixtureLibrary.class.getName();
        final CountDownLatch locked = new CountDownLatch(1);
        final CountDownLatch runtimeStarted = new CountDownLatch(1);

        Thread transformThread = new Thread(new Runnable() {
            @Override
            public void run() {
                synchronized (target) {
                    locked.countDown();
                    try {
                        runtimeStarted.await();
                        // wait until the runtime thread is blocked by the lock of the target class loader
                        Thread.sleep(500);
                        pluginClassLoader.loadClass(className);
                    } catch (Exception ignored) {
                    }
                }
            }
        }, "transform");
        Thread runtimeThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    locked.await();
                    runtimeStarted.countDown();
                    pluginClassLoader.loadClass(className);
                } catch (Exception ignored) {
                }
            }
        }, "runtime");
        transformThread.setDaemon(true);
        runtimeThread.setDaemon(true);
        transformThread.start();
        runtimeThread.start();

        transformThread.join(10000);
        runtimeThread.join(10000);
        Assertions.assertFalse(transformThread.isAlive(), "transform thread is blocked");
        Assertions.assertFalse(runtimeThread.isAlive(), "runtime thread is blocked");
    }

    @Test
    public void getResourceAsStream() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();
        String internalName = PluginJarFixture.toEntryName(FixtureInterceptor.class);

        try (InputStream stream = injector.getResourceAsStream(target, internalName)) {
            Assertions.assertNotNull(stream);
            Assertions.assertArrayEquals(PluginJarFixture.readClass(FixtureInterceptor.class), IOUtils.toByteArray(stream));
        }
        // The class that is read as a resource is not loaded.
        PluginClassLoader pluginClassLoader = PluginClassLoaderRegistry.find(target);
        Assertions.assertNotNull(pluginClassLoader);
        Assertions.assertFalse(pluginClassLoader.isLoaded(INTERCEPTOR));
        // The exposed classes are defined into the target class loader.
        Assertions.assertSame(target, target.loadClass(FixtureGetter.class.getName()).getClassLoader());
    }

    @Test
    public void getResourceAsStream_advice() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();

        try (InputStream stream = injector.getResourceAsStream(target, PluginJarFixture.toEntryName(FixtureAspect.class))) {
            Assertions.assertNotNull(stream);
            Assertions.assertArrayEquals(PluginJarFixture.readClass(FixtureAspect.class), IOUtils.toByteArray(stream));
        }
    }

    @Test
    public void getResourceAsStream_adviceViolation() throws Exception {
        // The body of FixtureViolationAspect refers to a class of the plugin jar.
        ClassInjector injector = newInjector(newPluginJar(FixtureViolationAspect.class));
        ClassLoader target = new TargetClassLoader();

        // The advice is not returned, so it is not copied into the target class.
        Assertions.assertNull(injector.getResourceAsStream(target, PluginJarFixture.toEntryName(FixtureViolationAspect.class)));
        Assertions.assertThrows(ClassNotFoundException.class, () -> target.loadClass(FixtureAspectHelper.class.getName()));
        // The advice that keeps the rule and the class that is not an advice are returned.
        try (InputStream stream = injector.getResourceAsStream(target, PluginJarFixture.toEntryName(FixtureAspect.class))) {
            Assertions.assertNotNull(stream);
        }
        try (InputStream stream = injector.getResourceAsStream(target, PluginJarFixture.toEntryName(FixtureAspectHelper.class))) {
            Assertions.assertNotNull(stream);
        }
    }

    @Test
    public void injectClass_requirement() throws Exception {
        // The class that is not exposed is checked when it is defined.
        ClassInjector rejected = newInjector(PluginJarFixture.PLUGIN_PACKAGE + ":" + FixtureMissing.class.getName());
        ClassLoader rejectedTarget = new TargetClassLoader();
        Assertions.assertThrows(PinpointException.class, () -> rejected.injectClass(rejectedTarget, INTERCEPTOR));

        ClassInjector accepted = newInjector(PluginJarFixture.PLUGIN_PACKAGE + ":" + FixtureLibrary.class.getName());
        Class<?> interceptorClass = accepted.injectClass(new TargetClassLoader(), INTERCEPTOR);
        Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
    }

    @Test
    public void injectClass_accessorViolation() throws Exception {
        // The field type of FixtureReferenceAccessor is a class of the plugin jar.
        ClassInjector injector = newInjector(newPluginJar(FixtureReferenceAccessor.class, FixtureReferenceHolder.class));
        ClassLoader target = new TargetClassLoader();
        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);

        // The accessor is not defined into the target class loader, so InstrumentClass.addField() rejects it.
        Assertions.assertThrows(ClassNotFoundException.class, () -> target.loadClass(FixtureReferenceAccessor.class.getName()));
        Assertions.assertThrows(ClassNotFoundException.class, () -> target.loadClass(FixtureReferenceHolder.class.getName()));
        Class<?> accessorClass = injector.injectClass(target, FixtureReferenceAccessor.class.getName());
        Assertions.assertSame(interceptorClass.getClassLoader(), accessorClass.getClassLoader());
        // It is still read as a resource. Only the advice is not returned.
        try (InputStream stream = injector.getResourceAsStream(target, PluginJarFixture.toEntryName(FixtureReferenceAccessor.class))) {
            Assertions.assertNotNull(stream);
        }
        // the others are not affected
        Assertions.assertSame(target, target.loadClass(FixtureAccessor.class.getName()).getClassLoader());
        Assertions.assertEquals("library-helper", invoke(interceptorClass, "call"));
    }

    @Test
    public void getResource() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();
        ClassLoader pluginClassLoader = injector.injectClass(target, INTERCEPTOR).getClassLoader();

        // a resource of the plugin jar is found by the plugin class loader
        try (InputStream stream = pluginClassLoader.getResourceAsStream(PluginJarFixture.toEntryName(FixtureHelper.class))) {
            Assertions.assertNotNull(stream);
        }
        Assertions.assertNull(target.getResource(PluginJarFixture.toEntryName(FixtureHelper.class)));
    }

    @Test
    public void classLoaderIsCollected() throws Exception {
        ClassInjector injector = newInjector();

        WeakReference<?>[] references = injectAndRelease(injector);

        // the registry must not keep the target class loader and the plugin class loader alive
        for (int i = 0; i < 100 && (references[0].get() != null || references[1].get() != null); i++) {
            System.gc();
            Thread.sleep(50);
        }
        Assertions.assertNull(references[0].get(), "target class loader");
        Assertions.assertNull(references[1].get(), "plugin class loader");
    }

    @Test
    public void pluginClassLoaderIsKeptByTargetClassLoader() throws Exception {
        ClassInjector injector = newInjector();
        ClassLoader target = new TargetClassLoader();
        WeakReference<ClassLoader> reference = new WeakReference<>(injector.injectClass(target, INTERCEPTOR).getClassLoader());

        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(50);
        }

        // the plugin class loader lives as long as the target class loader
        Assertions.assertNotNull(reference.get());
        Assertions.assertSame(reference.get(), injector.injectClass(target, INTERCEPTOR).getClassLoader());
    }

    @Test
    public void getOrCreate_anchorFailure() {
        ClassLoader target = new TargetClassLoader();
        DefineClass failure = new DefineClass() {
            @Override
            public Class<?> defineClass(ClassLoader classLoader, String className, byte[] b) {
                throw new IllegalStateException("define failure");
            }
        };

        Assertions.assertThrows(PinpointException.class, () -> PluginClassLoaderRegistry.getOrCreate(target, failure));
        // the plugin class loader that is not anchored is not registered
        Assertions.assertNull(PluginClassLoaderRegistry.find(target));

        PluginClassLoader pluginClassLoader = PluginClassLoaderRegistry.getOrCreate(target, defineClass);
        Assertions.assertSame(pluginClassLoader, PluginClassLoaderRegistry.find(target));
    }

    @Test
    public void getOrCreate_anchoredBeforeReturn() {
        final ClassLoader target = new TargetClassLoader();
        final List<PluginClassLoader> found = new ArrayList<>();
        DefineClass recorder = new DefineClass() {
            @Override
            public Class<?> defineClass(ClassLoader classLoader, String className, byte[] b) {
                // The other threads must not get the plugin class loader that is not anchored yet.
                found.add(PluginClassLoaderRegistry.find(target));
                return defineClass.defineClass(classLoader, className, b);
            }
        };

        PluginClassLoader pluginClassLoader = PluginClassLoaderRegistry.getOrCreate(target, recorder);

        Assertions.assertEquals(1, found.size());
        Assertions.assertNull(found.get(0));
        Assertions.assertSame(pluginClassLoader, PluginClassLoaderRegistry.find(target));
        Assertions.assertSame(pluginClassLoader, PluginClassLoaderRegistry.getOrCreate(target, recorder));
    }

    private WeakReference<?>[] injectAndRelease(ClassInjector injector) throws Exception {
        ClassLoader target = new TargetClassLoader();
        Class<?> interceptorClass = injector.injectClass(target, INTERCEPTOR);
        invoke(interceptorClass, "call");
        return new WeakReference<?>[]{new WeakReference<>(target), new WeakReference<>(interceptorClass.getClassLoader())};
    }

    private Object invoke(Class<?> interceptorClass, String methodName) throws Exception {
        Object interceptor = interceptorClass.getDeclaredConstructor().newInstance();
        Method method = interceptorClass.getMethod(methodName);
        return method.invoke(interceptor);
    }

    private ClassInjector newInjector() throws Exception {
        return newInjector(PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES));
    }

    private ClassInjector newInjector(String requirement) throws Exception {
        File pluginJar = PluginJarFixture.newPluginJar(PluginJarFixture.PLUGIN_CLASSES);
        return new PluginClassLoaderHandler(defineClass, PluginJarFixture.newPluginConfig(pluginJar, Collections.singletonList(requirement)));
    }

    // the classes of the plugin jar and the others
    private File newPluginJar(Class<?>... classes) throws Exception {
        List<Class<?>> pluginClasses = new ArrayList<>(Arrays.asList(PluginJarFixture.PLUGIN_CLASSES));
        pluginClasses.addAll(Arrays.asList(classes));
        return PluginJarFixture.newPluginJar(pluginClasses.toArray(new Class<?>[0]));
    }

    private ClassInjector newInjector(File pluginJar) {
        return new PluginClassLoaderHandler(defineClass, PluginJarFixture.newPluginConfig(pluginJar));
    }

    // Looks up the class of its own first, then the parent. e.g. the web application class loader of tomcat
    private static class ChildFirstTargetClassLoader extends TargetClassLoader {
        ChildFirstTargetClassLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> clazz = findLoadedClass(name);
                if (clazz == null) {
                    try {
                        clazz = findClass(name);
                    } catch (ClassNotFoundException e) {
                        clazz = getParent().loadClass(name);
                    }
                }
                if (resolve) {
                    resolveClass(clazz);
                }
                return clazz;
            }
        }
    }

    // a jar that has the library class only
    private URL libraryUrl() throws Exception {
        File libraryJar = PluginJarFixture.newPluginJar(FixtureLibrary.class);
        return libraryJar.toURI().toURL();
    }
}
