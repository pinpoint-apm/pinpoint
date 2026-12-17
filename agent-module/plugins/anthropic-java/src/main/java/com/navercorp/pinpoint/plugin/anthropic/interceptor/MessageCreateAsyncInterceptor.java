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

import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.SpanEventSimpleAroundInterceptorForPlugin;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScope;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScopeInvocation;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicAttributes;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicCall;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicCompletionMethodDescriptor;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicConstants;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicPluginConfig;
import com.navercorp.pinpoint.plugin.anthropic.AsyncMessageCallback;

import java.util.concurrent.CompletableFuture;

/**
 * MessageServiceAsyncImpl.create(MessageCreateParams, RequestOptions): CompletableFuture
 * <p>
 * The returned future cannot be replaced, so a whenComplete callback is registered on it. The
 * future returned by whenComplete is intentionally ignored; the caller's future is unchanged.
 * <p>
 * The SDK hands the HTTP send to another thread before create returns ({@code thenComposeAsync}, on the common
 * ForkJoinPool or on the completionExecutor of the versions that have one), so the call's AsyncContext is recorded
 * when create starts and attached to the {@link AnthropicConstants#ASYNC_CALL_SCOPE}: the RequestOptions that the SDK
 * builds for the call take it to that thread ({@link RequestOptionsConstructorInterceptor},
 * {@link HttpClientExecuteAsyncInterceptor}). The completion callback continues the same context, as a span event has
 * one next async id.
 */
public class MessageCreateAsyncInterceptor extends SpanEventSimpleAroundInterceptorForPlugin {
    private final boolean markError;
    private final InterceptorScope scope;

    public MessageCreateAsyncInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor, InterceptorScope scope) {
        super(traceContext, methodDescriptor);
        this.markError = AnthropicPluginConfig.isMarkError(traceContext.getProfilerConfig());
        this.scope = scope;
        traceContext.cacheApi(AnthropicCompletionMethodDescriptor.ASYNC);
    }

    @Override
    protected void doInBeforeTrace(SpanEventRecorder recorder, Object target, Object[] args) {
        recorder.recordServiceType(AnthropicConstants.ANTHROPIC);
        AnthropicAttributes.recordRequest(recorder, target, args, false);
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
            AnthropicAttributes.recordCall(recorder, false, AnthropicConstants.STATUS_ERROR, throwable);
            recorder.recordException(markError, throwable);
            return;
        }
        if (!(result instanceof CompletableFuture)) {
            // The end of the call is not observed: it is recorded here, without its response.
            AnthropicAttributes.recordCall(recorder, false, null, null);
            return;
        }
        final long startNanos = (startFrame instanceof Long) ? (Long) startFrame : System.nanoTime();
        final AsyncContext asyncContext = (attachment instanceof AsyncContext) ? (AsyncContext) attachment : recorder.recordNextAsyncContext();
        final AnthropicCall call = AnthropicAttributes.newCall(target, args, false);
        ((CompletableFuture<Object>) result).whenComplete(new AsyncMessageCallback(asyncContext, startNanos, markError, call));
    }

    private InterceptorScopeInvocation currentInvocation() {
        if (scope == null) {
            return null;
        }
        return scope.getCurrentInvocation();
    }
}
