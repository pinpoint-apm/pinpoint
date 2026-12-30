/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.web.trace.dao.hbase;

import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.trace.OtelServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.web.trace.span.SpanFilters;
import com.navercorp.pinpoint.web.vo.GetTraceInfo;
import com.navercorp.pinpoint.web.vo.SpanHint;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.function.Predicate;


public class SpanQueryBuilderTest {

    private static final int COLLECTOR_ACCEPTOR_TIME = 100;
    private static final int RESPONSE_TIME = 200;
    private static final ServerTraceId txId = new PinpointServerTraceId("agent", 1, 2);

    @Test
    public void spanQuery_build() {
        SpanHint spanHint = new SpanHint(COLLECTOR_ACCEPTOR_TIME, RESPONSE_TIME, "appName", "agentId");

        SpanQueryBuilder builder = new SpanQueryBuilder();
        GetTraceInfo traceInfo = new GetTraceInfo(txId, spanHint);
        SpanQuery spanQuery = builder.build(traceInfo);

        SpanBo span = new SpanBo();
        span.setTransactionId(new PinpointServerTraceId("agent", 1, 2));
        span.setCollectorAcceptTime(100);
        span.setElapsed(200);
        span.getSpanOwner().setApplicationName("appName");
        span.getSpanOwner().setAgentId("agentId");

        Assertions.assertEquals(spanQuery.getTransactionId(), span.getTransactionId());
        Assertions.assertTrue(spanQuery.getSpanFilter().test(span));
    }

    @Test
    public void spanFilter() {

        SpanHint spanHint = new SpanHint(COLLECTOR_ACCEPTOR_TIME, RESPONSE_TIME, "appName");

        SpanQueryBuilder builder = new SpanQueryBuilder();
        Predicate<SpanBo> filter = builder.newSpanFilter(txId, spanHint);

        SpanBo span = new SpanBo();
        span.setTransactionId(txId);
        span.setCollectorAcceptTime(100);
        span.setElapsed(200);
        span.getSpanOwner().setApplicationName("appName");

        Assertions.assertTrue(filter.test(span));
    }

    @Test
    public void spanFilter_false() {

        SpanHint spanHint = new SpanHint(COLLECTOR_ACCEPTOR_TIME, RESPONSE_TIME, "appName");

        SpanQueryBuilder builder = new SpanQueryBuilder();
        Predicate<SpanBo> filter = builder.newSpanFilter(txId, spanHint);

        SpanBo span = new SpanBo();

        Assertions.assertFalse(filter.test(span));
    }

    @Test
    public void spanFilterWithAgentId_false() {

        SpanHint spanHint = new SpanHint(COLLECTOR_ACCEPTOR_TIME, RESPONSE_TIME, "appName", "agentId");

        SpanQueryBuilder builder = new SpanQueryBuilder();
        Predicate<SpanBo> filter = builder.newSpanFilter(txId, spanHint);

        SpanBo span = new SpanBo();

        Assertions.assertFalse(filter.test(span));
    }

    @Test
    public void spanFilter_txid() {

        Predicate<SpanBo> filter = SpanFilters.transactionIdFilter(txId);

        SpanBo span = new SpanBo();
        span.setTransactionId(txId);

        Assertions.assertTrue(filter.test(span));
    }

    @Test
    public void spanFilter_txid_false() {

        Predicate<SpanBo> filter = SpanFilters.transactionIdFilter(txId);

        Assertions.assertFalse(filter.test(newSpan(new PinpointServerTraceId("agent", 1, 3))));
        Assertions.assertFalse(filter.test(newSpan(new PinpointServerTraceIdV2(newTraceId(1)))));
        Assertions.assertFalse(filter.test(newSpan(null)));
    }

    @Test
    public void spanFilter_txid_sameTraceId() {
        ServerTraceId v2 = new PinpointServerTraceIdV2(newTraceId(1));
        ServerTraceId otel = new OtelServerTraceId(newTraceId(1));

        // the type is that of the span, the requested string may be read as the other type
        Assertions.assertTrue(SpanFilters.transactionIdFilter(v2).test(newSpan(v2)));
        Assertions.assertTrue(SpanFilters.transactionIdFilter(v2).test(newSpan(otel)));
        Assertions.assertTrue(SpanFilters.transactionIdFilter(otel).test(newSpan(v2)));
        Assertions.assertTrue(SpanFilters.transactionIdFilter(otel).test(newSpan(otel)));
    }

    @Test
    public void spanFilter_txid_otherTraceId() {
        Predicate<SpanBo> filter = SpanFilters.transactionIdFilter(new OtelServerTraceId(newTraceId(1)));

        Assertions.assertFalse(filter.test(newSpan(new PinpointServerTraceIdV2(newTraceId(2)))));
        Assertions.assertFalse(filter.test(newSpan(new OtelServerTraceId(newTraceId(2)))));
        Assertions.assertFalse(filter.test(newSpan(txId)));
        Assertions.assertFalse(filter.test(newSpan(null)));
    }

    private byte[] newTraceId(int lastByte) {
        final byte[] traceId = new byte[16];
        traceId[15] = (byte) lastByte;
        return traceId;
    }

    private SpanBo newSpan(ServerTraceId transactionId) {
        SpanBo span = new SpanBo();
        span.setTransactionId(transactionId);
        return span;
    }

    @Test
    public void spanFilter_collectorAcceptTime() {

        Predicate<SpanBo> filter = SpanFilters.collectorAcceptTimeFilter(COLLECTOR_ACCEPTOR_TIME);

        SpanBo span = new SpanBo();
        span.setCollectorAcceptTime(COLLECTOR_ACCEPTOR_TIME);

        Assertions.assertTrue(filter.test(span));
    }

    @Test
    public void spanFilter_responseTime() {

        Predicate<SpanBo> filter = SpanFilters.responseTimeFilter(RESPONSE_TIME);

        SpanBo span = new SpanBo();
        span.setElapsed(RESPONSE_TIME);

        Assertions.assertTrue(filter.test(span));
    }

    @Test
    public void spanFilter_agentId() {

        Predicate<SpanBo> filter = SpanFilters.agentIdFilter("agentId");

        SpanBo span = new SpanBo();
        span.getSpanOwner().setAgentId("agentId");

        Assertions.assertTrue(filter.test(span));
    }
}
