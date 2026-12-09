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
package com.navercorp.pinpoint.plugin.aws.sdk.s3.interceptor;

import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.AroundInterceptor;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.common.util.ArrayArgumentUtils;
import com.navercorp.pinpoint.plugin.aws.sdk.s3.S3ExecutionAttributeUtils;
import software.amazon.awssdk.core.internal.http.RequestExecutionContext;

import java.util.Objects;

/**
 * Marks one HTTP attempt of an S3 call, so that the HTTP client plugin keeps its event out of the server map.
 * No event is recorded here. The destination is recorded by {@link BaseClientHandlerInvokeInterceptor}.
 */
public class MakeHttpRequestStageInterceptor implements AroundInterceptor {
    private final PluginLogger logger = PluginLogManager.getLogger(this.getClass());

    private final TraceContext traceContext;

    public MakeHttpRequestStageInterceptor(TraceContext traceContext) {
        this.traceContext = Objects.requireNonNull(traceContext, "traceContext");
    }

    @Override
    public void before(Object target, Object[] args) {
        try {
            final Trace trace = currentS3Trace(args);
            if (trace != null) {
                ScopeUtils.entryClientDestinationScope(trace);
            }
        } catch (Throwable th) {
            if (logger.isWarnEnabled()) {
                logger.warn("BEFORE. Caused:{}", th.getMessage(), th);
            }
        }
    }

    @Override
    public void after(Object target, Object[] args, Object result, Throwable throwable) {
        try {
            final Trace trace = currentS3Trace(args);
            if (trace != null) {
                ScopeUtils.leaveClientDestinationScope(trace);
            }
        } catch (Throwable th) {
            if (logger.isWarnEnabled()) {
                logger.warn("AFTER. Caused:{}", th.getMessage(), th);
            }
        }
    }

    private Trace currentS3Trace(Object[] args) {
        final Trace trace = traceContext.currentTraceObject();
        if (trace == null) {
            return null;
        }
        final RequestExecutionContext context = ArrayArgumentUtils.getArgument(args, 1, RequestExecutionContext.class);
        if (context == null) {
            return null;
        }
        if (!S3ExecutionAttributeUtils.isS3(context.executionAttributes())) {
            return null;
        }
        return trace;
    }
}
