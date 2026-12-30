/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.profiler.context.provider;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.navercorp.pinpoint.profiler.context.config.ContextConfig;
import com.navercorp.pinpoint.profiler.context.id.DefaultTraceIdFactory;
import com.navercorp.pinpoint.profiler.context.id.TimeRandomTraceIdFactory;
import com.navercorp.pinpoint.profiler.context.id.TraceIdFactory;
import com.navercorp.pinpoint.profiler.context.module.AgentStartTime;
import com.navercorp.pinpoint.profiler.name.ObjectName;

import java.util.Objects;

public class TraceIdFactoryProvider implements Provider<TraceIdFactory> {

    private static final int TRACE_ID_VERSION_2 = 2;

    private final ContextConfig contextConfig;
    private final ObjectName objectName;
    private final long agentStartTime;

    @Inject
    public TraceIdFactoryProvider(ContextConfig contextConfig, ObjectName objectName, @AgentStartTime long agentStartTime) {
        this.contextConfig = Objects.requireNonNull(contextConfig, "contextConfig");
        this.objectName = Objects.requireNonNull(objectName, "objectName");
        this.agentStartTime = agentStartTime;
    }

    @Override
    public TraceIdFactory get() {
        if (contextConfig.getTraceIdVersion() == TRACE_ID_VERSION_2) {
            return new TimeRandomTraceIdFactory();
        }
        return new DefaultTraceIdFactory(objectName, agentStartTime);
    }
}
