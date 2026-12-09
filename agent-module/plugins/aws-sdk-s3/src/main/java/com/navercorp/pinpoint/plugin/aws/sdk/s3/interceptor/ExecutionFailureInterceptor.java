/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.plugin.aws.sdk.s3.interceptor;

import com.navercorp.pinpoint.bootstrap.async.AsyncContextAccessorUtils;
import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.AsyncContextTraceBlockSimpleAroundInterceptor;
import com.navercorp.pinpoint.common.util.ArrayArgumentUtils;
import com.navercorp.pinpoint.plugin.aws.sdk.s3.AwsSdkS3Constants;
import com.navercorp.pinpoint.plugin.aws.sdk.s3.AwsSdkS3PluginConfig;
import com.navercorp.pinpoint.plugin.aws.sdk.s3.S3ExecutionAttributeUtils;
import software.amazon.awssdk.core.internal.http.RequestExecutionContext;

/**
 * Records the failure of an asynchronous call.
 * An error response such as 404 completes the returned future exceptionally without calling onError() of the response handler.
 */
public class ExecutionFailureInterceptor extends AsyncContextTraceBlockSimpleAroundInterceptor {
    private final boolean markError;

    public ExecutionFailureInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor) {
        super(traceContext, methodDescriptor);
        this.markError = AwsSdkS3PluginConfig.isMarkError(traceContext.getProfilerConfig());
    }

    // The target is a static method. BaseClientHandlerInterceptor keeps the AsyncContext in the ExecutionContext of an asynchronous call.
    @Override
    protected AsyncContext getAsyncContext(Object target, Object[] args) {
        final RequestExecutionContext context = ArrayArgumentUtils.getArgument(args, 0, RequestExecutionContext.class);
        if (context == null) {
            return null;
        }
        return AsyncContextAccessorUtils.getAsyncContext(context.executionContext());
    }

    @Override
    protected boolean checkBeforeTraceBlockBegin(AsyncContext asyncContext, Trace trace, Object target, Object[] args) {
        final RequestExecutionContext context = ArrayArgumentUtils.getArgument(args, 0, RequestExecutionContext.class);
        if (context == null) {
            return false;
        }
        return S3ExecutionAttributeUtils.isS3(context.executionAttributes());
    }

    @Override
    public void doInBeforeTrace(SpanEventRecorder recorder, AsyncContext asyncContext, Object target, Object[] args) {
        recorder.recordServiceType(AwsSdkS3Constants.AWS_SDK_S3_INTERNAL);
    }

    @Override
    public void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        recorder.recordApi(methodDescriptor);
        final Throwable failure = ArrayArgumentUtils.getArgument(args, 1, Throwable.class);
        if (failure != null) {
            recorder.recordException(markError, failure);
        }
    }
}
