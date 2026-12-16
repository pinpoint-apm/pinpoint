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

package com.navercorp.pinpoint.profiler.instrument;

import com.navercorp.pinpoint.bootstrap.instrument.InstrumentException;
import com.navercorp.pinpoint.bootstrap.interceptor.Interceptor;
import com.navercorp.pinpoint.profiler.instrument.interceptor.InterceptorDefinition;
import com.navercorp.pinpoint.profiler.instrument.interceptor.InterceptorDefinitionFactory;
import com.navercorp.pinpoint.profiler.instrument.interceptor.InterceptorHolderIdGenerator;
import com.navercorp.pinpoint.profiler.instrument.interceptor.InterceptorLazyLoadingSupplierTest;
import com.navercorp.pinpoint.profiler.interceptor.factory.InterceptorFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Runs a woven method whose interceptor cannot be created. The method has to run as if it were not
 * woven, for every interceptor shape.
 */
public class ASMMethodNodeAdapterEmptyInterceptorTest {
    private static final InterceptorHolderIdGenerator ID_GENERATOR = new InterceptorHolderIdGenerator();
    private static final String TARGET_CLASS_NAME = "com.navercorp.pinpoint.profiler.instrument.mock.ReturnClass";

    // the factory fails for every interceptor
    private final InterceptorFactory failingFactory = (interceptorClass, providedArguments, scopeInfo, methodDescriptor) -> {
        throw new IllegalStateException("failed to create " + interceptorClass.getName());
    };

    private ASMClassNodeLoader.TestClassLoader classLoader;

    @BeforeEach
    public void before() {
        this.classLoader = ASMClassNodeLoader.getClassLoader();
    }

    @Test
    public void plainInterceptor() throws Exception {
        assertMethodRuns(InterceptorLazyLoadingSupplierTest.PlainInterceptor.class);
    }

    @Test
    public void blockInterceptor() throws Exception {
        assertMethodRuns(InterceptorLazyLoadingSupplierTest.BlockInterceptor.class);
    }

    @Test
    public void blockApiIdAwareInterceptor() throws Exception {
        assertMethodRuns(InterceptorLazyLoadingSupplierTest.BlockApiIdAwareInterceptor.class);
    }

    @Test
    public void blockStaticInterceptor() throws Exception {
        assertMethodRuns(InterceptorLazyLoadingSupplierTest.BlockStaticInterceptor.class);
    }

    private void assertMethodRuns(Class<? extends Interceptor> interceptorClass) throws Exception {
        final Class<?> clazz = weave(interceptorClass);

        // the constructor is woven too
        final Object target = clazz.getDeclaredConstructor().newInstance();
        final Method returnInt = clazz.getDeclaredMethod("returnInt");
        final Method returnString = clazz.getDeclaredMethod("returnString");

        Assertions.assertEquals(1, returnInt.invoke(target));
        Assertions.assertEquals("s", returnString.invoke(target));
        // the no-op interceptor stays in the holder, so the next call takes the same path
        Assertions.assertEquals(1, returnInt.invoke(target));
    }

    private Class<?> weave(Class<? extends Interceptor> interceptorClass) throws ClassNotFoundException {
        final InterceptorDefinition interceptorDefinition = new InterceptorDefinitionFactory().createInterceptorDefinition(interceptorClass);
        classLoader.setTrace(false);
        classLoader.setVerify(false);
        classLoader.setTargetClassName(TARGET_CLASS_NAME);
        classLoader.setCallbackHandler(new ASMClassNodeLoader.CallbackHandler() {
            @Override
            public void handle(ClassNode classNode) {
                final List<MethodNode> methodNodes = classNode.methods;
                for (MethodNode methodNode : methodNodes) {
                    if (methodNode.name.equals("<clinit>")) {
                        continue;
                    }
                    final ASMMethodNodeAdapter methodNodeAdapter = new ASMMethodNodeAdapter(classNode.name, methodNode);
                    if (methodNodeAdapter.isAbstract() || methodNodeAdapter.isNative()) {
                        continue;
                    }
                    try {
                        final ASMInterceptorHolder interceptorHolder = ASMInterceptorHolder.create(ID_GENERATOR, classLoader, failingFactory, interceptorClass, null, null, null);
                        methodNodeAdapter.addBeforeInterceptor(interceptorHolder, interceptorDefinition, 99);
                        methodNodeAdapter.addAfterInterceptor(interceptorHolder, interceptorDefinition, 99);
                    } catch (InstrumentException e) {
                        throw new RuntimeException(e);
                    }
                }
            }
        });
        return classLoader.loadClass(TARGET_CLASS_NAME);
    }
}
