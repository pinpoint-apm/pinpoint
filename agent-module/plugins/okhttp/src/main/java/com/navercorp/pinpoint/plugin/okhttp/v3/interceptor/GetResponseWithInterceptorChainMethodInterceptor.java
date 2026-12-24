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

package com.navercorp.pinpoint.plugin.okhttp.v3.interceptor;

import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.AroundInterceptor;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.plugin.okhttp.v3.ClientDestinationCallAccessor;

/**
 * RealCall.getResponseWithInterceptorChain()
 * <p>
 * A call enqueued inside the client destination scope ({@link RealCallEnqueueMethodInterceptor}) sends its request
 * inside the scope on the dispatcher thread too. The scope covers the request only: the callback of the call, which
 * runs the code of the caller, is called after it.
 */
public class GetResponseWithInterceptorChainMethodInterceptor implements AroundInterceptor {
    private final TraceContext traceContext;

    public GetResponseWithInterceptorChainMethodInterceptor(TraceContext traceContext) {
        this.traceContext = traceContext;
    }

    @Override
    public void before(Object target, Object[] args) {
        if (!isClientDestinationCall(target)) {
            return;
        }
        final Trace trace = traceContext.currentTraceObject();
        if (trace != null) {
            ScopeUtils.entryClientDestinationScope(trace);
        }
    }

    @Override
    public void after(Object target, Object[] args, Object result, Throwable throwable) {
        if (!isClientDestinationCall(target)) {
            return;
        }
        final Trace trace = traceContext.currentTraceObject();
        if (trace != null) {
            ScopeUtils.leaveClientDestinationScope(trace);
        }
    }

    private static boolean isClientDestinationCall(Object target) {
        return target instanceof ClientDestinationCallAccessor
                && ((ClientDestinationCallAccessor) target)._$PINPOINT$_getClientDestinationCall();
    }
}
