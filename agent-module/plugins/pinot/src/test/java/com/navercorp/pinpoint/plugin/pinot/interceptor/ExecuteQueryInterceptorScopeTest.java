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
import com.navercorp.pinpoint.bootstrap.context.scope.TraceScope;
import com.navercorp.pinpoint.bootstrap.util.ScopeUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The client destination scope must be left when the query ends, also with an exception.
 * A scope that stays active removes the later HTTP calls of the same trace from the server map.
 */
public class ExecuteQueryInterceptorScopeTest {

    private static final Object TARGET = new Object();
    private static final Object[] ARGS = {"localhost:8099", "SELECT COUNT(*) FROM myTable"};

    private TraceContext traceContext;
    private Trace trace;
    private SpanEventRecorder recorder;
    private TestTraceScope scope;

    @BeforeEach
    public void setUp() {
        traceContext = mock(TraceContext.class);
        trace = mock(Trace.class);
        recorder = mock(SpanEventRecorder.class);
        scope = new TestTraceScope();

        when(traceContext.currentTraceObject()).thenReturn(trace);
        when(trace.traceBlockBegin()).thenReturn(recorder);
        when(trace.currentSpanEventRecorder()).thenReturn(recorder);
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);
    }

    @Test
    public void asyncQuery() {
        final ExecuteQueryAsyncInterceptor interceptor = new ExecuteQueryAsyncInterceptor(traceContext, mock(MethodDescriptor.class));

        interceptor.before(TARGET, ARGS);
        assertThat(scope.isActive()).isTrue();

        interceptor.after(TARGET, ARGS, null, null);
        assertThat(scope.isActive()).isFalse();
        verify(trace).traceBlockEnd();
    }

    @Test
    public void asyncQueryWithException() {
        final ExecuteQueryAsyncInterceptor interceptor = new ExecuteQueryAsyncInterceptor(traceContext, mock(MethodDescriptor.class));

        interceptor.before(TARGET, ARGS);
        interceptor.after(TARGET, ARGS, null, new IllegalStateException("fail"));

        assertThat(scope.isActive()).isFalse();
    }

    @Test
    public void syncQuery() {
        final ExecuteQueryInterceptor interceptor = new ExecuteQueryInterceptor(traceContext, mock(MethodDescriptor.class));

        interceptor.before(TARGET, ARGS);
        assertThat(scope.isActive()).isTrue();

        interceptor.after(TARGET, ARGS, null, null);
        assertThat(scope.isActive()).isFalse();
    }

    @Test
    public void syncQueryWithException() {
        final ExecuteQueryInterceptor interceptor = new ExecuteQueryInterceptor(traceContext, mock(MethodDescriptor.class));

        interceptor.before(TARGET, ARGS);
        interceptor.after(TARGET, ARGS, null, new IllegalStateException("fail"));

        assertThat(scope.isActive()).isFalse();
    }

    @Test
    public void recorderFailure() {
        final ExecuteQueryAsyncInterceptor interceptor = new ExecuteQueryAsyncInterceptor(traceContext, mock(MethodDescriptor.class));
        // the scope is entered before the event is recorded and left before the result is recorded
        when(recorder.recordSqlInfo(ARGS[1].toString())).thenThrow(new IllegalStateException("fail"));

        interceptor.before(TARGET, ARGS);
        assertThat(scope.isActive()).isTrue();

        interceptor.after(TARGET, ARGS, null, null);
        assertThat(scope.isActive()).isFalse();
    }

    @Test
    public void sequentialQueries() {
        final ExecuteQueryAsyncInterceptor interceptor = new ExecuteQueryAsyncInterceptor(traceContext, mock(MethodDescriptor.class));

        interceptor.before(TARGET, ARGS);
        interceptor.after(TARGET, ARGS, null, new IllegalStateException("fail"));
        interceptor.before(TARGET, ARGS);
        interceptor.after(TARGET, ARGS, null, null);

        assertThat(scope.isActive()).isFalse();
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
