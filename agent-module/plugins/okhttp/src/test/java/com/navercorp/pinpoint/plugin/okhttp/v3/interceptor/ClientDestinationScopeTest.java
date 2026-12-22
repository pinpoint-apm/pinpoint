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

package com.navercorp.pinpoint.plugin.okhttp.v3.interceptor;

import com.navercorp.pinpoint.bootstrap.config.ProfilerConfig;
import com.navercorp.pinpoint.bootstrap.context.MethodDescriptor;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.TraceContext;
import com.navercorp.pinpoint.bootstrap.context.TraceId;
import com.navercorp.pinpoint.bootstrap.context.scope.TraceScope;
import com.navercorp.pinpoint.bootstrap.interceptor.scope.InterceptorScope;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import com.navercorp.pinpoint.plugin.okhttp.OkHttpConstants;
import com.navercorp.pinpoint.plugin.okhttp.v3.ClientDestinationCallAccessor;
import okhttp3.Interceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Inside the client destination scope of its caller, e.g. an LLM SDK, an OkHttp request stays in the call tree but is
 * not a link of the server map, also when the call is enqueued and its request is sent on a dispatcher thread.
 */
public class ClientDestinationScopeTest {

    private TraceContext traceContext;
    private SpanEventRecorder recorder;

    @BeforeEach
    public void setUp() {
        traceContext = mock(TraceContext.class);
        when(traceContext.getProfilerConfig()).thenReturn(mock(ProfilerConfig.class));
        recorder = mock(SpanEventRecorder.class);
    }

    @Test
    public void outsideScope() {
        sendRequest(newTrace(recorder));

        verify(recorder).recordServiceType(OkHttpConstants.OK_HTTP_CLIENT);
    }

    @Test
    public void insideScope() {
        final Trace trace = newTrace(recorder);
        ScopeUtils.entryClientDestinationScope(trace);

        sendRequest(trace);

        verify(recorder).recordServiceType(OkHttpConstants.OK_HTTP_CLIENT_INTERNAL);
    }

    @Test
    public void enqueuedInsideScope() {
        final Trace callerTrace = newTrace(mock(SpanEventRecorder.class));
        ScopeUtils.entryClientDestinationScope(callerTrace);
        final TestCall call = new TestCall();
        enqueue(callerTrace, call);

        final Trace dispatcherTrace = newTrace(recorder);
        sendOnDispatcher(dispatcherTrace, call);

        verify(recorder).recordServiceType(OkHttpConstants.OK_HTTP_CLIENT_INTERNAL);
        // the callback of the call, the code of the caller, runs outside the scope
        assertThat(ScopeUtils.isClientDestinationScope(dispatcherTrace)).isFalse();
    }

    @Test
    public void enqueuedOutsideScope() {
        final TestCall call = new TestCall();
        enqueue(newTrace(mock(SpanEventRecorder.class)), call);

        sendOnDispatcher(newTrace(recorder), call);

        verify(recorder).recordServiceType(OkHttpConstants.OK_HTTP_CLIENT);
    }

    private Trace newTrace(SpanEventRecorder recorder) {
        final Trace trace = mock(Trace.class);
        final TestTraceScope scope = new TestTraceScope();
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);
        when(trace.traceBlockBegin()).thenReturn(recorder);
        final TraceId traceId = mock(TraceId.class);
        when(trace.getTraceId()).thenReturn(traceId);
        when(traceId.getNextTraceId()).thenReturn(mock(TraceId.class));
        return trace;
    }

    private void enqueue(Trace trace, TestCall call) {
        when(traceContext.currentTraceObject()).thenReturn(trace);
        new RealCallEnqueueMethodInterceptor(traceContext, mock(MethodDescriptor.class)).before(call, new Object[1]);
    }

    private void sendOnDispatcher(Trace trace, TestCall call) {
        final GetResponseWithInterceptorChainMethodInterceptor getResponse = new GetResponseWithInterceptorChainMethodInterceptor(traceContext);
        when(traceContext.currentTraceObject()).thenReturn(trace);
        getResponse.before(call, new Object[0]);
        sendRequest(trace);
        getResponse.after(call, new Object[0], null, null);
    }

    private void sendRequest(Trace trace) {
        when(traceContext.currentTraceObject()).thenReturn(trace);
        final BridgeInterceptorInterceptMethodInterceptor bridge = new BridgeInterceptorInterceptMethodInterceptor(traceContext, mock(MethodDescriptor.class), mock(InterceptorScope.class));
        bridge.before(new Object(), new Object[]{mock(Interceptor.Chain.class)});
    }

    private static class TestCall implements ClientDestinationCallAccessor {
        private boolean clientDestinationCall;

        @Override
        public void _$PINPOINT$_setClientDestinationCall(boolean clientDestinationCall) {
            this.clientDestinationCall = clientDestinationCall;
        }

        @Override
        public boolean _$PINPOINT$_getClientDestinationCall() {
            return clientDestinationCall;
        }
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
