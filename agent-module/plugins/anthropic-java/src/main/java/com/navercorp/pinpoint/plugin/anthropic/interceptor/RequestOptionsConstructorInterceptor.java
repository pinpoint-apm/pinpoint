/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.plugin.anthropic.interceptor;

import com.navercorp.pinpoint.bootstrap.async.AsyncContextAccessor;
import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.interceptor.AroundInterceptor;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScope;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScopeInvocation;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicConstants;

/**
 * The constructors of RequestOptions, only inside an async create ({@link AnthropicConstants#ASYNC_CALL_SCOPE}): each
 * RequestOptions that the call builds takes the call's AsyncContext. The SDK hands the last of them, with the
 * request, to its HTTP client for every attempt of the call, retries included
 * ({@link HttpClientExecuteAsyncInterceptor}). The shared {@code RequestOptions.none()} is built outside any call and
 * never carries a context.
 */
public class RequestOptionsConstructorInterceptor implements AroundInterceptor {
    private final InterceptorScope scope;

    public RequestOptionsConstructorInterceptor(InterceptorScope scope) {
        this.scope = scope;
    }

    @Override
    public void before(Object target, Object[] args) {
    }

    @Override
    public void after(Object target, Object[] args, Object result, Throwable throwable) {
        if (!(target instanceof AsyncContextAccessor) || scope == null) {
            return;
        }
        final InterceptorScopeInvocation invocation = scope.getCurrentInvocation();
        if (invocation == null) {
            return;
        }
        final Object attachment = invocation.getAttachment();
        if (attachment instanceof AsyncContext) {
            ((AsyncContextAccessor) target)._$PINPOINT$_setAsyncContext((AsyncContext) attachment);
        }
    }
}
