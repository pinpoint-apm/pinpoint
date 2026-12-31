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

package com.navercorp.pinpoint.web.trace.service;

import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.bo.SpanOwner;
import com.navercorp.pinpoint.common.server.bo.TraceSourceType;
import com.navercorp.pinpoint.common.server.trace.ApiParserProvider;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.io.SpanVersion;
import com.navercorp.pinpoint.loader.service.AnnotationKeyRegistryService;
import com.navercorp.pinpoint.loader.service.ServiceTypeRegistryService;
import com.navercorp.pinpoint.web.component.AnnotationKeyMatcherService;
import com.navercorp.pinpoint.web.trace.callstacks.AnnotationRecordFormatter;
import com.navercorp.pinpoint.web.trace.callstacks.AttributeBoWriter;
import com.navercorp.pinpoint.web.trace.callstacks.RecordSet;
import com.navercorp.pinpoint.web.trace.span.CallTree;
import com.navercorp.pinpoint.web.trace.span.MetaSpanCallTreeFactory;
import com.navercorp.pinpoint.web.trace.span.SpanAlign;
import com.navercorp.pinpoint.web.trace.span.SpanCallTree;
import com.navercorp.pinpoint.web.trace.span.SpanFilters;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class TransactionInfoServiceImplTest {

    private static final long START_TIME = 1670305848569L;

    private final TransactionInfoService service = newService();

    @Test
    public void viewPoint_withoutFilterCondition_rootSpanMissing() {
        // the root span was not collected: an Unknown span is placed on top of the collected span
        CallTree callTree = new MetaSpanCallTreeFactory().unknown(START_TIME);
        callTree.add(newCallTree("agent-b", "app-b", 2, 1));

        RecordSet recordSet = service.createRecordSet(callTree.iterator(), searchFilter(null));

        assertThat(recordSet.getAgentId()).isEqualTo("agent-b");
        assertThat(recordSet.getApplicationName()).isEqualTo("app-b");
        assertThat(recordSet.getFocusCallStackId()).isEqualTo(recordSet.getRecordList().get(1).getId());
    }

    @Test
    public void viewPoint_withoutFilterCondition_firstSpan() {
        CallTree callTree = newCallTree("agent-a", "app-a", 1, -1);
        callTree.add(newCallTree("agent-b", "app-b", 2, 1));

        RecordSet recordSet = service.createRecordSet(callTree.iterator(), searchFilter(null));

        assertThat(recordSet.getAgentId()).isEqualTo("agent-a");
        assertThat(recordSet.getApplicationName()).isEqualTo("app-a");
    }

    @Test
    public void viewPoint_agentId() {
        CallTree callTree = newCallTree("agent-a", "app-a", 1, -1);
        callTree.add(newCallTree("agent-b", "app-b", 2, 1));

        RecordSet recordSet = service.createRecordSet(callTree.iterator(), searchFilter("agent-b"));

        assertThat(recordSet.getAgentId()).isEqualTo("agent-b");
        assertThat(recordSet.getApplicationName()).isEqualTo("app-b");
    }

    private static Predicate<SpanBo> searchFilter(String agentId) {
        return SpanFilters.spanFilter(-1, agentId, 0);
    }

    private static CallTree newCallTree(String agentId, String applicationName, long spanId, long parentSpanId) {
        SpanBo spanBo = new SpanBo(SpanVersion.TRACE_V2, TraceSourceType.PINPOINT, new SpanOwner());
        spanBo.getSpanOwner().setAgentId(agentId);
        spanBo.getSpanOwner().setAgentName("");
        spanBo.getSpanOwner().setApplicationName(applicationName);
        spanBo.getSpanOwner().setServiceName("DEFAULT");
        spanBo.getSpanOwner().setServiceUid(() -> ServiceUid.DEFAULT);
        spanBo.setTransactionId(new PinpointServerTraceId("agent-a", START_TIME, 1));
        spanBo.setSpanId(spanId);
        spanBo.setParentSpanId(parentSpanId);
        spanBo.setTraceTime(START_TIME, 10, TimeUnit.MILLISECONDS);
        return new SpanCallTree(new SpanAlign(spanBo));
    }

    private static TransactionInfoService newService() {
        AnnotationKeyMatcherService annotationKeyMatcherService = mock(AnnotationKeyMatcherService.class);
        ServiceTypeRegistryService registry = mock(ServiceTypeRegistryService.class);
        AnnotationKeyRegistryService annotationKeyRegistryService = mock(AnnotationKeyRegistryService.class);
        when(annotationKeyRegistryService.findAnnotationKey(anyInt())).thenReturn(AnnotationKey.ARGS0);
        RecorderFactoryProvider recorderFactoryProvider = new RecorderFactoryProvider(registry, annotationKeyMatcherService,
                annotationKeyRegistryService, mock(AnnotationRecordFormatter.class), new ApiParserProvider(),
                new AttributeBoWriter(new JsonMapper()));
        return new TransactionInfoServiceImpl(annotationKeyMatcherService, Optional.empty(), recorderFactoryProvider, registry);
    }
}
