/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.navercorp.pinpoint.plugin.jdbc.clickhouse.interceptor;

import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.plugin.jdbc.interceptor.DriverConnectInterceptorV2;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.common.trace.ServiceType;

/**
 * {@link DriverConnectInterceptorV2} that keeps the event of the HTTP client called inside out of the server map.
 */
public class ClickHouseDriverConnectInterceptor extends DriverConnectInterceptorV2 {

    public ClickHouseDriverConnectInterceptor(TraceContext traceContext, MethodDescriptor descriptor, ServiceType serviceType, boolean recordConnection) {
        super(traceContext, descriptor, serviceType, recordConnection);
    }

    @Override
    protected void beforeTrace(Trace trace, SpanEventRecorder recorder, Object target, Object[] args) {
        ScopeUtils.entryClientDestinationScope(trace);
    }

    @Override
    protected void afterTrace(Trace trace, SpanEventRecorder recorder, Object target, Object[] args, Object result, Throwable throwable) {
        ScopeUtils.leaveClientDestinationScope(trace);
    }
}
