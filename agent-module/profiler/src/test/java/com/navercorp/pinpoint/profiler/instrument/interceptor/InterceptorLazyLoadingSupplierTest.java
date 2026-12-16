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

package com.navercorp.pinpoint.profiler.instrument.interceptor;

import com.navercorp.pinpoint.bootstrap.context.TraceBlock;
import com.navercorp.pinpoint.bootstrap.interceptor.AroundInterceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockApiIdAwareAroundInterceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockAroundInterceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockAroundInterceptor0;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockAroundInterceptor1;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockAroundInterceptor2;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockAroundInterceptor3;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockAroundInterceptor4;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockAroundInterceptor5;
import com.navercorp.pinpoint.bootstrap.interceptor.BlockStaticAroundInterceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.Interceptor;
import com.navercorp.pinpoint.profiler.interceptor.factory.InterceptorFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class InterceptorLazyLoadingSupplierTest {

    private final InterceptorDefinitionFactory definitionFactory = new InterceptorDefinitionFactory();

    // the factory fails for every interceptor
    private final InterceptorFactory failingFactory = (interceptorClass, providedArguments, scopeInfo, methodDescriptor) -> {
        throw new IllegalStateException("failed to create " + interceptorClass.getName());
    };

    // The woven method casts the interceptor to the base interface of its shape.
    // The no-op interceptor returned on a failure has to pass that cast.
    private void assertEmptyInterceptor(Class<? extends Interceptor> interceptorClass) {
        final Interceptor interceptor = new InterceptorLazyLoadingSupplier(failingFactory, interceptorClass, null, null, null).get();

        final Class<? extends Interceptor> baseClass = definitionFactory.createInterceptorDefinition(interceptorClass).getInterceptorBaseClass();
        Assertions.assertInstanceOf(baseClass, interceptor, interceptorClass.getSimpleName());
    }

    @Test
    public void plainInterceptor() {
        assertEmptyInterceptor(PlainInterceptor.class);
    }

    @Test
    public void blockInterceptor() {
        assertEmptyInterceptor(BlockInterceptor.class);
        assertEmptyInterceptor(BlockApiIdAwareInterceptor.class);
        assertEmptyInterceptor(BlockStaticInterceptor.class);
    }

    @Test
    public void blockInterceptor_fixedArguments() {
        final Interceptor interceptor = InterceptorLazyLoadingSupplier.emptyInterceptor(BlockInterceptor.class);

        Assertions.assertInstanceOf(BlockAroundInterceptor0.class, interceptor);
        Assertions.assertInstanceOf(BlockAroundInterceptor1.class, interceptor);
        Assertions.assertInstanceOf(BlockAroundInterceptor2.class, interceptor);
        Assertions.assertInstanceOf(BlockAroundInterceptor3.class, interceptor);
        Assertions.assertInstanceOf(BlockAroundInterceptor4.class, interceptor);
        Assertions.assertInstanceOf(BlockAroundInterceptor5.class, interceptor);
    }

    @Test
    public void blockInterceptor_noop() {
        final BlockAroundInterceptor interceptor = (BlockAroundInterceptor) InterceptorLazyLoadingSupplier.emptyInterceptor(BlockInterceptor.class);

        final TraceBlock block = interceptor.before(this, new Object[0]);
        Assertions.assertNull(block);
        interceptor.after(block, this, new Object[0], null, null);
    }

    public static class PlainInterceptor implements AroundInterceptor {
        @Override
        public void before(Object target, Object[] args) {
        }

        @Override
        public void after(Object target, Object[] args, Object result, Throwable throwable) {
        }
    }

    public static class BlockInterceptor implements BlockAroundInterceptor {
        @Override
        public TraceBlock before(Object target, Object[] args) {
            return null;
        }

        @Override
        public void after(TraceBlock block, Object target, Object[] args, Object result, Throwable throwable) {
        }
    }

    public static class BlockApiIdAwareInterceptor implements BlockApiIdAwareAroundInterceptor {
        @Override
        public TraceBlock before(Object target, int apiId, Object[] args) {
            return null;
        }

        @Override
        public void after(TraceBlock block, Object target, int apiId, Object[] args, Object result, Throwable throwable) {
        }
    }

    public static class BlockStaticInterceptor implements BlockStaticAroundInterceptor {
        @Override
        public TraceBlock before(Object target, String className, String methodName, String parameterDescription, Object[] args) {
            return null;
        }

        @Override
        public void after(TraceBlock block, Object target, String className, String methodName, String parameterDescription, Object[] args, Object result, Throwable throwable) {
        }
    }
}
