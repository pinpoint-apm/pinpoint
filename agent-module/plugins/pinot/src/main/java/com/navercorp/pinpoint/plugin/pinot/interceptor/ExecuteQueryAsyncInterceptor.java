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

package com.navercorp.pinpoint.plugin.pinot.interceptor;

import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.interceptor.SpanEventSimpleAroundInterceptorForPlugin;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.common.util.ArrayArgumentUtils;
import com.navercorp.pinpoint.plugin.pinot.PinotConstants;

/**
 * JsonAsyncHttpPinotClientTransport.executeQueryAsync(String brokerAddress, String query)
 * <p>
 * The method returns before the response arrives, so the elapsed time of the event is the time of the call.
 */
public class ExecuteQueryAsyncInterceptor extends SpanEventSimpleAroundInterceptorForPlugin {

    public ExecuteQueryAsyncInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor) {
        super(traceContext, methodDescriptor);
    }

    @Override
    protected void beforeTrace(Trace trace, SpanEventRecorder recorder, Object target, Object[] args) {
        // The HTTP client called inside must not add the broker to the server map again.
        ScopeUtils.entryClientDestinationScope(trace);
    }

    @Override
    protected void afterTrace(Trace trace, SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        ScopeUtils.leaveClientDestinationScope(trace);
    }

    @Override
    protected void doInBeforeTrace(SpanEventRecorder recorder, Object target, Object[] args) throws Exception {
        recorder.recordServiceType(PinotConstants.PINOT_EXECUTE_QUERY);

        final String brokerAddress = ArrayArgumentUtils.getArgument(args, 0, String.class);
        if (brokerAddress != null) {
            recorder.recordEndPoint(brokerAddress);
            recorder.recordDestinationId(brokerAddress);
        } else {
            recorder.recordDestinationId("UNKNOWN");
        }

        final String query = ArrayArgumentUtils.getArgument(args, 1, String.class);
        if (query != null) {
            recorder.recordSqlInfo(query);
        }
    }

    @Override
    protected void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) throws Exception {
        recorder.recordApi(methodDescriptor);
        recorder.recordException(throwable);
    }
}
