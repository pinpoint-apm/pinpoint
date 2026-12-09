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
package com.navercorp.pinpoint.plugin.ning.asynchttpclient.interceptor;

import com.navercorp.pinpoint.bootstrap.config.ProfilerConfig;
import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.context.scope.TraceScope;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.plugin.ning.asynchttpclient.NingAsyncHttpClientConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ExecuteInterceptorTest {

    private ExecuteInterceptor interceptor;
    private Trace trace;
    private SpanEventRecorder recorder;
    // without a Request the interceptor stops after the service type
    private final Object[] args = new Object[0];

    @BeforeEach
    public void setUp() {
        final TraceContext traceContext = mock(TraceContext.class);
        when(traceContext.getProfilerConfig()).thenReturn(mock(ProfilerConfig.class));
        when(traceContext.getApplicationName()).thenReturn("test-application");
        interceptor = new ExecuteInterceptor(traceContext, mock(MethodDescriptor.class));
        trace = mock(Trace.class);
        recorder = mock(SpanEventRecorder.class);
    }

    @Test
    public void outsideClientDestinationScope() {
        interceptor.beforeTrace(trace, recorder, new Object(), args);

        verify(recorder).recordServiceType(NingAsyncHttpClientConstants.ASYNC_HTTP_CLIENT);
        verify(recorder, never()).recordServiceType(NingAsyncHttpClientConstants.ASYNC_HTTP_CLIENT_INTERNAL);
    }

    @Test
    public void insideClientDestinationScope() {
        final TestTraceScope scope = new TestTraceScope();
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);
        ScopeUtils.entryClientDestinationScope(trace);

        interceptor.beforeTrace(trace, recorder, new Object(), args);

        // not a statistics type, the caller records the destination
        verify(recorder).recordServiceType(NingAsyncHttpClientConstants.ASYNC_HTTP_CLIENT_INTERNAL);
        verify(recorder, never()).recordServiceType(NingAsyncHttpClientConstants.ASYNC_HTTP_CLIENT);
    }

    @Test
    public void afterClientDestinationScope() {
        final TestTraceScope scope = new TestTraceScope();
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);
        ScopeUtils.entryClientDestinationScope(trace);
        ScopeUtils.leaveClientDestinationScope(trace);

        interceptor.beforeTrace(trace, recorder, new Object(), args);

        verify(recorder).recordServiceType(NingAsyncHttpClientConstants.ASYNC_HTTP_CLIENT);
    }

    private static class TestTraceScope implements TraceScope {
        private int depth = 0;

        @Override
        public String getName() {
            return ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE;
        }

        @Override
        public boolean tryEnter() {
            depth++;
            return true;
        }

        @Override
        public boolean canLeave() {
            return depth > 0;
        }

        @Override
        public void leave() {
            depth--;
        }

        @Override
        public boolean isActive() {
            return depth > 0;
        }
    }
}
