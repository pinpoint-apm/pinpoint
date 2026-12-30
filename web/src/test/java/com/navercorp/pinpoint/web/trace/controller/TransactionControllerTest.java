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

package com.navercorp.pinpoint.web.trace.controller;

import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.loader.service.ServiceTypeRegistryService;
import com.navercorp.pinpoint.web.applicationmap.config.MapProperties;
import com.navercorp.pinpoint.web.applicationmap.service.FilteredMapService;
import com.navercorp.pinpoint.web.hyperlink.HyperLinkFactory;
import com.navercorp.pinpoint.web.service.ScatterChartService;
import com.navercorp.pinpoint.web.trace.callstacks.RecordSet;
import com.navercorp.pinpoint.web.trace.service.SpanResult;
import com.navercorp.pinpoint.web.trace.service.SpanService;
import com.navercorp.pinpoint.web.trace.service.TransactionInfoService;
import com.navercorp.pinpoint.web.trace.span.CallTreeIterator;
import com.navercorp.pinpoint.web.trace.span.TraceState;
import com.navercorp.pinpoint.web.trace.view.TransactionCallTreeViewModel;
import com.navercorp.pinpoint.web.view.LogLinkBuilder;
import com.navercorp.pinpoint.web.view.LogLinkView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TransactionControllerTest {

    private static final String V1 = "agent-1^1699626600000^1";
    private static final String V2 = "AZz_-w8QESAhMEFSY3SFlg^2^0";
    private static final String V2_HEX = "019cfffb0f1011202130415263748596";
    private static final String OTEL_HEX = "da20c11e62a64f66bfcba1245cb84159";

    private final SpanService spanService = mock(SpanService.class);
    private final TransactionInfoService transactionInfoService = mock(TransactionInfoService.class);
    private final LogLinkBuilder logLinkBuilder = mock(LogLinkBuilder.class);

    private final TransactionController controller = new TransactionController(mock(MapProperties.class), spanService,
            transactionInfoService, mock(FilteredMapService.class), mock(HyperLinkFactory.class), logLinkBuilder,
            mock(ScatterChartService.class), mock(ServiceTypeRegistryService.class));

    @BeforeEach
    public void setUp() {
        ReflectionTestUtils.setField(controller, "callstackSelectSpansLimit", -1);
    }

    @Test
    public void trace_v2RequestedByHex() {
        assertTransactionId(V2_HEX, V2, V2);
    }

    @Test
    public void trace_requestedByStoredNotation() {
        assertTransactionId(V1, V1, V1);
        assertTransactionId(V2, V2, V2);
        assertTransactionId(OTEL_HEX, OTEL_HEX, OTEL_HEX);
    }

    @Test
    public void trace_viewPointOfLinkedTransaction() {
        assertTransactionId(OTEL_HEX, V2, OTEL_HEX);
        assertTransactionId(V1, V2, V1);
    }

    @Test
    public void trace_noViewPoint() {
        assertTransactionId(V2_HEX, null, V2_HEX);
    }

    private void assertTransactionId(String requested, String viewPoint, String expected) {
        reset(logLinkBuilder);
        RecordSet recordSet = new RecordSet();
        recordSet.setRecordList(List.of());
        if (viewPoint != null) {
            recordSet.setTransactionId(ServerTraceId.of(viewPoint));
        }
        when(spanService.selectSpan(any(), any(), any()))
                .thenReturn(new SpanResult(TraceState.State.COMPLETE, mock(CallTreeIterator.class)));
        when(transactionInfoService.createRecordSet(any(), any())).thenReturn(recordSet);
        when(logLinkBuilder.build(any(), anyLong(), any(), anyLong())).thenReturn(new LogLinkView(true, "", "", ""));

        TransactionCallTreeViewModel view = controller.getTrace(requested, 0, null, -1, null, -1);

        assertThat(view.getTransactionId()).isEqualTo(expected);
        verify(logLinkBuilder).build(eq(expected), anyLong(), any(), anyLong());
    }
}
