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
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.SpanEventSimpleAroundInterceptorForPlugin;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.plugin.openai.OpenAiAttributes;
import com.navercorp.pinpoint.plugin.openai.OpenAiCompletionMethodDescriptor;
import com.navercorp.pinpoint.plugin.openai.OpenAiConstants;
import com.navercorp.pinpoint.plugin.openai.OpenAiPluginConfig;
import com.navercorp.pinpoint.plugin.openai.OpenAiStreamState;
import com.navercorp.pinpoint.plugin.openai.OpenAiStreamStateAccessor;

/**
 * ChatCompletionServiceImpl.createStreaming(ChatCompletionCreateParams, RequestOptions): StreamResponse
 * <p>
 * This span event covers sending the request and receiving the response headers. The rest of the
 * stream is recorded later as an OPENAI_INTERNAL event under the AsyncContext created here.
 */
public class ChatCompletionCreateStreamingInterceptor extends SpanEventSimpleAroundInterceptorForPlugin {
    private final boolean markError;

    public ChatCompletionCreateStreamingInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor) {
        super(traceContext, methodDescriptor);
        this.markError = OpenAiPluginConfig.isMarkError(traceContext.getProfilerConfig());
        traceContext.cacheApi(OpenAiCompletionMethodDescriptor.STREAM);
    }

    @Override
    protected void beforeTrace(Trace trace, SpanEventRecorder recorder, Object target, Object[] args) {
        // The HTTP client called inside must not add the endpoint to the server map again, the LLM event records it.
        ScopeUtils.entryClientDestinationScope(trace);
    }

    @Override
    protected void afterTrace(Trace trace, SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        ScopeUtils.leaveClientDestinationScope(trace);
    }

    @Override
    protected void doInBeforeTrace(SpanEventRecorder recorder, Object target, Object[] args) {
        recorder.recordServiceType(OpenAiConstants.OPENAI);
        OpenAiAttributes.recordRequest(recorder, target, args, true);
        recorder.attachFrameObject(System.nanoTime());
    }

    @Override
    protected void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        final Object startFrame = recorder.detachFrameObject();
        recorder.recordApi(methodDescriptor);
        if (throwable != null) {
            OpenAiAttributes.recordCall(recorder, true, OpenAiConstants.STATUS_ERROR, throwable);
            recorder.recordException(markError, throwable);
            return;
        }
        if (!(result instanceof OpenAiStreamStateAccessor)) {
            // The stream is not observed (profiler.openai.stream.enable=false weaves no accessor): the call is
            // recorded here, without its usage.
            OpenAiAttributes.recordCall(recorder, true, null, null);
            return;
        }
        final long startNanos = (startFrame instanceof Long) ? (Long) startFrame : System.nanoTime();
        final AsyncContext asyncContext = recorder.recordNextAsyncContext();
        final OpenAiStreamState state = OpenAiAttributes.newStreamState(asyncContext, startNanos, args, markError,
                OpenAiAttributes.newCall(target, args, true));
        ((OpenAiStreamStateAccessor) result)._$PINPOINT$_setOpenAiStreamState(state);
    }
}
