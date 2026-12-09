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
package com.navercorp.pinpoint.bootstrap.util;

import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.scope.TraceScope;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ScopeUtilsClientDestinationScopeTest {

    @Test
    public void entryAddsScopeWhenAbsent() {
        final Trace trace = mock(Trace.class);
        final TestTraceScope scope = new TestTraceScope();
        // not found at first, found after addScope()
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(null, scope);

        ScopeUtils.entryClientDestinationScope(trace);

        verify(trace).addScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE);
        assertThat(scope.isActive()).isTrue();
    }

    @Test
    public void entryReusesScope() {
        final Trace trace = mock(Trace.class);
        final TestTraceScope scope = new TestTraceScope();
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);

        ScopeUtils.entryClientDestinationScope(trace);

        verify(trace, never()).addScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE);
        assertThat(ScopeUtils.isClientDestinationScope(trace)).isTrue();
    }

    @Test
    public void leave() {
        final Trace trace = mock(Trace.class);
        final TestTraceScope scope = new TestTraceScope();
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);

        ScopeUtils.entryClientDestinationScope(trace);
        assertThat(ScopeUtils.leaveClientDestinationScope(trace)).isTrue();

        assertThat(ScopeUtils.isClientDestinationScope(trace)).isFalse();
    }

    @Test
    public void nestedEntry() {
        final Trace trace = mock(Trace.class);
        final TestTraceScope scope = new TestTraceScope();
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);

        ScopeUtils.entryClientDestinationScope(trace);
        ScopeUtils.entryClientDestinationScope(trace);

        ScopeUtils.leaveClientDestinationScope(trace);
        assertThat(ScopeUtils.isClientDestinationScope(trace)).isTrue();

        ScopeUtils.leaveClientDestinationScope(trace);
        assertThat(ScopeUtils.isClientDestinationScope(trace)).isFalse();
    }

    @Test
    public void leaveWithoutEntry() {
        final Trace trace = mock(Trace.class);
        final TestTraceScope scope = new TestTraceScope();
        when(trace.getScope(ScopeUtils.CLIENT_DESTINATION_TRACE_SCOPE)).thenReturn(scope);

        assertThat(ScopeUtils.leaveClientDestinationScope(trace)).isFalse();
        assertThat(ScopeUtils.isClientDestinationScope(trace)).isFalse();
    }

    @Test
    public void notInScopeWhenAbsent() {
        final Trace trace = mock(Trace.class);

        assertThat(ScopeUtils.isClientDestinationScope(trace)).isFalse();
        assertThat(ScopeUtils.leaveClientDestinationScope(trace)).isTrue();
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
