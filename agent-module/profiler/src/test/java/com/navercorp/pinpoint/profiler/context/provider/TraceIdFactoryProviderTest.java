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

import com.navercorp.pinpoint.common.config.util.ValueAnnotationProcessor;
import com.navercorp.pinpoint.profiler.context.config.ContextConfig;
import com.navercorp.pinpoint.profiler.context.config.DefaultContextConfig;
import com.navercorp.pinpoint.profiler.context.id.DefaultTraceIdFactory;
import com.navercorp.pinpoint.profiler.context.id.TimeRandomTraceIdFactory;
import com.navercorp.pinpoint.profiler.context.id.TraceIdFactory;
import com.navercorp.pinpoint.profiler.name.v1.ObjectNameV1;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Properties;

public class TraceIdFactoryProviderTest {

    @Test
    public void version_notSet() {
        Assertions.assertEquals(DefaultTraceIdFactory.class, newFactory(new Properties()).getClass());
    }

    @Test
    public void version_1() {
        Assertions.assertEquals(DefaultTraceIdFactory.class, newFactory("1").getClass());
    }

    @Test
    public void version_2() {
        Assertions.assertEquals(TimeRandomTraceIdFactory.class, newFactory("2").getClass());
    }

    private TraceIdFactory newFactory(String version) {
        Properties properties = new Properties();
        properties.setProperty("profiler.traceid.version", version);
        return newFactory(properties);
    }

    private TraceIdFactory newFactory(Properties properties) {
        ContextConfig contextConfig = new DefaultContextConfig();
        new ValueAnnotationProcessor().process(contextConfig, key -> properties.getProperty(key));
        return new TraceIdFactoryProvider(contextConfig, new ObjectNameV1("agentId", "agentName", "applicationName"), 1700000000000L).get();
    }
}
