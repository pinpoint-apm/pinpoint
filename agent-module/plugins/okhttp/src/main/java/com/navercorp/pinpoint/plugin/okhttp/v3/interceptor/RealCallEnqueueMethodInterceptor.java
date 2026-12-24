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

import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.BasicMethodInterceptor;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.plugin.okhttp.OkHttpConstants;
import com.navercorp.pinpoint.plugin.okhttp.v3.ClientDestinationCallAccessor;

/**
 * RealCall.enqueue(Callback)
 * <p>
 * The request of an enqueued call is sent on a dispatcher thread, where the client destination scope of the caller
 * is not active. A call enqueued inside the scope is marked, so that its request enters the scope again there
 * ({@link GetResponseWithInterceptorChainMethodInterceptor}).
 */
public class RealCallEnqueueMethodInterceptor extends BasicMethodInterceptor {
    private final TraceContext traceContext;

    public RealCallEnqueueMethodInterceptor(TraceContext traceContext, MethodDescriptor descriptor) {
        super(traceContext, descriptor, OkHttpConstants.OK_HTTP_CLIENT_INTERNAL);
        this.traceContext = traceContext;
    }

    @Override
    public void before(Object target, Object[] args) {
        super.before(target, args);
        if (!(target instanceof ClientDestinationCallAccessor)) {
            return;
        }
        final Trace trace = traceContext.currentTraceObject();
        if (trace != null && ScopeUtils.isClientDestinationScope(trace)) {
            ((ClientDestinationCallAccessor) target)._$PINPOINT$_setClientDestinationCall(true);
        }
    }
}
