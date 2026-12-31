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

/**
 * The instance methods of RequestOptions that return a RequestOptions: one derived from a RequestOptions that carries
 * the AsyncContext of an async call keeps it, so that options derived on the thread of the HTTP send still take the
 * call there ({@link RequestOptionsConstructorInterceptor}). With a tracer of its own OpenTelemetry tracing set, the
 * SDK derives the options of the send that way, on the thread of the send ({@code withApiCallOtelContext}).
 */
public class RequestOptionsDeriveInterceptor implements AroundInterceptor {

    @Override
    public void before(Object target, Object[] args) {
    }

    @Override
    public void after(Object target, Object[] args, Object result, Throwable throwable) {
        if (result == target || !(target instanceof AsyncContextAccessor) || !(result instanceof AsyncContextAccessor)) {
            return;
        }
        final AsyncContext asyncContext = ((AsyncContextAccessor) target)._$PINPOINT$_getAsyncContext();
        if (asyncContext == null) {
            return;
        }
        final AsyncContextAccessor derived = (AsyncContextAccessor) result;
        if (derived._$PINPOINT$_getAsyncContext() == null) {
            derived._$PINPOINT$_setAsyncContext(asyncContext);
        }
    }
}
