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

package com.navercorp.pinpoint.plugin.openai.interceptor;

import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.SpanEventSimpleAroundInterceptorForPlugin;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScope;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScopeInvocation;
import com.navercorp.pinpoint.plugin.openai.AsyncChatCompletionCallback;
import com.navercorp.pinpoint.plugin.openai.OpenAiAttributes;
import com.navercorp.pinpoint.plugin.openai.OpenAiCall;
import com.navercorp.pinpoint.plugin.openai.OpenAiCompletionMethodDescriptor;
import com.navercorp.pinpoint.plugin.openai.OpenAiConstants;
import com.navercorp.pinpoint.plugin.openai.OpenAiPluginConfig;

import java.util.concurrent.CompletableFuture;

/**
 * ChatCompletionServiceAsyncImpl.create(ChatCompletionCreateParams, RequestOptions): CompletableFuture
 * <p>
 * The returned future cannot be replaced, so a whenComplete callback is registered on it. The
 * future returned by whenComplete is intentionally ignored; the caller's future is unchanged.
 * <p>
 * The SDK hands the HTTP send to another thread before create returns ({@code thenComposeAsync}), so the call's
 * AsyncContext is recorded when create starts and attached to the {@link OpenAiConstants#ASYNC_CALL_SCOPE}: the
 * RequestOptions that the SDK builds for the call take it to that thread
 * ({@link RequestOptionsConstructorInterceptor}, {@link HttpClientExecuteAsyncInterceptor}). The completion
 * callback continues the same context, as a span event has one next async id.
 */
public class ChatCompletionCreateAsyncInterceptor extends SpanEventSimpleAroundInterceptorForPlugin {
    private final boolean markError;
    private final InterceptorScope scope;

    public ChatCompletionCreateAsyncInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor, InterceptorScope scope) {
        super(traceContext, methodDescriptor);
        this.markError = OpenAiPluginConfig.isMarkError(traceContext.getProfilerConfig());
        this.scope = scope;
        traceContext.cacheApi(OpenAiCompletionMethodDescriptor.ASYNC);
    }

    @Override
    protected void doInBeforeTrace(SpanEventRecorder recorder, Object target, Object[] args) {
        recorder.recordServiceType(OpenAiConstants.OPENAI);
        OpenAiAttributes.recordRequest(recorder, target, args, false);
        recorder.attachFrameObject(System.nanoTime());
        final InterceptorScopeInvocation invocation = currentInvocation();
        if (invocation != null) {
            invocation.setAttachment(recorder.recordNextAsyncContext());
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        final Object startFrame = recorder.detachFrameObject();
        final InterceptorScopeInvocation invocation = currentInvocation();
        // the AsyncContext of the call, attached by doInBeforeTrace
        final Object attachment = (invocation != null) ? invocation.removeAttachment() : null;
        recorder.recordApi(methodDescriptor);
        if (throwable != null) {
            OpenAiAttributes.recordCall(recorder, false, OpenAiConstants.STATUS_ERROR, throwable);
            recorder.recordException(markError, throwable);
            return;
        }
        if (!(result instanceof CompletableFuture)) {
            // The end of the call is not observed: it is recorded here, without its response.
            OpenAiAttributes.recordCall(recorder, false, null, null);
            return;
        }
        final long startNanos = (startFrame instanceof Long) ? (Long) startFrame : System.nanoTime();
        final AsyncContext asyncContext = (attachment instanceof AsyncContext) ? (AsyncContext) attachment : recorder.recordNextAsyncContext();
        final OpenAiCall call = OpenAiAttributes.newCall(target, args, false);
        ((CompletableFuture<Object>) result).whenComplete(new AsyncChatCompletionCallback(asyncContext, startNanos, markError, call));
    }

    private InterceptorScopeInvocation currentInvocation() {
        if (scope == null) {
            return null;
        }
        return scope.getCurrentInvocation();
    }
}
