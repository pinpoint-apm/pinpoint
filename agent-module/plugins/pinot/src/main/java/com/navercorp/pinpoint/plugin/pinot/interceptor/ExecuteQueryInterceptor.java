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
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.plugin.pinot.PinotQueryException;
import org.apache.pinot.client.BrokerResponse;

/**
 * JsonAsyncHttpPinotClientTransport.executeQuery(String brokerAddress, String query)
 * <p>
 * The method waits for the response, so the elapsed time of the event is the response time.
 */
public class ExecuteQueryInterceptor extends ExecuteQueryAsyncInterceptor {

    public ExecuteQueryInterceptor(TraceContext traceContext, MethodDescriptor methodDescriptor) {
        super(traceContext, methodDescriptor);
    }

    @Override
    protected void doInAfterTrace(SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) throws Exception {
        recorder.recordApi(methodDescriptor);
        if (throwable != null) {
            recorder.recordException(throwable);
            return;
        }
        // The transport does not throw for the processing exceptions of the response body, Connection does that later.
        // Only hasExceptions() is used: getExceptions() returns a Jackson type that the shaded client jar relocates.
        if (result instanceof BrokerResponse) {
            final BrokerResponse brokerResponse = (BrokerResponse) result;
            if (brokerResponse.hasExceptions()) {
                recorder.recordException(new PinotQueryException("Broker response has processing exceptions"));
            }
        }
    }
}
