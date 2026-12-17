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

import com.navercorp.pinpoint.bootstrap.async.AsyncContextAccessorUtils;
import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.AsyncContextSpanEventSimpleAroundInterceptor;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicConstants;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicPluginConfig;

/**
 * OkHttpClient.executeAsync(HttpRequest, RequestOptions) of anthropic-java-client-okhttp: the HTTP send of an async
 * call.
 * <p>
 * The SDK runs it on another thread: the common ForkJoinPool, or the completionExecutor of ClientOptions
 * (anthropic-completion-thread-N by default) in the versions that have one, such as 3.15.0. That thread has no trace,
 * so the OkHttp plugin would record nothing and add no trace headers to the request.
 * The RequestOptions of the call carry its AsyncContext ({@link RequestOptionsConstructorInterceptor}): the send
 * continues the call's trace there, and every attempt, a retry too, is an asynchronous invocation under the call's
 * request event. On a thread that has a trace already, the send is an event of that trace.
 */
public class HttpClientExecuteAsyncInterceptor extends AsyncContextSpanEventSimpleAroundInterceptor {
    private static final int REQUEST_OPTIONS_INDEX = 1;

    private final boolean markError;

    public HttpClientExecuteAsyncInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor) {
        super(traceContext, methodDescriptor);
        this.markError = AnthropicPluginConfig.isMarkError(traceContext.getProfilerConfig());
    }

    @Override
    protected AsyncContext getAsyncContext(Object target, Object[] args) {
        return AsyncContextAccessorUtils.getAsyncContext(args, REQUEST_OPTIONS_INDEX);
    }

    @Override
    protected AsyncContext getAsyncContext(Object target, Object[] args, Object result, Throwable throwable) {
        return AsyncContextAccessorUtils.getAsyncContext(args, REQUEST_OPTIONS_INDEX);
    }

    @Override
    protected void beforeTrace(AsyncContext asyncContext, Trace trace, SpanEventRecorder recorder, Object target, Object[] args) {
        // The HTTP client called inside must not add the endpoint to the server map again, the LLM event records it.
        ScopeUtils.entryClientDestinationScope(trace);
    }

    @Override
    protected void afterTrace(AsyncContext asyncContext, Trace trace, SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        ScopeUtils.leaveClientDestinationScope(trace);
    }

    @Override
    protected void doInBeforeTrace(SpanEventRecorder recorder, AsyncContext asyncContext, Object target, Object[] args) {
    }

    @Override
    protected void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        recorder.recordServiceType(AnthropicConstants.ANTHROPIC_INTERNAL);
        recorder.recordApi(methodDescriptor);
        recorder.recordException(markError, throwable);
    }
}
