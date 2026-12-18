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

import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.SpanEventSimpleAroundInterceptorForPlugin;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.plugin.openai.OpenAiAttributes;
import com.navercorp.pinpoint.plugin.openai.OpenAiConstants;
import com.navercorp.pinpoint.plugin.openai.OpenAiPluginConfig;

/** ChatCompletionServiceImpl.create(ChatCompletionCreateParams, RequestOptions): ChatCompletion */
public class ChatCompletionCreateInterceptor extends SpanEventSimpleAroundInterceptorForPlugin {
    private final boolean markError;

    public ChatCompletionCreateInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor) {
        super(traceContext, methodDescriptor);
        this.markError = OpenAiPluginConfig.isMarkError(traceContext.getProfilerConfig());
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
        OpenAiAttributes.recordRequest(recorder, target, args, false);
    }

    @Override
    protected void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        recorder.recordApi(methodDescriptor);
        if (throwable != null) {
            OpenAiAttributes.recordCall(recorder, false, OpenAiConstants.STATUS_ERROR, throwable);
            recorder.recordException(markError, throwable);
            return;
        }
        OpenAiAttributes.recordCall(recorder, false, OpenAiConstants.STATUS_COMPLETED, null);
        OpenAiAttributes.recordResponse(recorder, result);
    }
}
