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

package com.navercorp.pinpoint.common.server.io;

import com.navercorp.pinpoint.common.server.bo.ParentApplication;
import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.bo.SpanChunkBo;
import com.navercorp.pinpoint.common.server.bo.SpanOwner;
import com.navercorp.pinpoint.common.server.bo.TraceSourceType;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.grpc.trace.PAcceptEvent;
import com.navercorp.pinpoint.grpc.trace.PParentInfo;
import com.navercorp.pinpoint.grpc.trace.PSpan;
import com.navercorp.pinpoint.grpc.trace.PSpanChunk;
import com.navercorp.pinpoint.grpc.trace.PTransactionId;
import com.navercorp.pinpoint.io.SpanVersion;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class GrpcSpanBinderTest {

    GrpcSpanBinder grpcSpanBinder = new GrpcSpanBinder();

    long requestTime = System.currentTimeMillis();
    ServerHeader header = new DefaultServerHeader("agentId-1", "agentName-1", "appName-1", "serviceName", () -> ServiceUid.DEFAULT, 1234, 1000, false);

    @Test
    void bindSpanBo_parentApplicationName_invalid() {

        PAcceptEvent event = PAcceptEvent.newBuilder()
                .setParentInfo(PParentInfo.newBuilder()
                        .setParentApplicationName("##invalidId")
                        .build())
                .build();
        PSpan span = newSpan(event);

        Assertions.assertThrows(IllegalArgumentException.class, () -> grpcSpanBinder.newSpanBo(span, header, requestTime));
    }

    @Test
    void bindSpanBo_parentApplicationName_valid() {

        PAcceptEvent event = PAcceptEvent.newBuilder()
                .setParentInfo(PParentInfo.newBuilder()
                        .setParentApplicationName("validId")
                        .setParentApplicationType(1000)
                        .build())
                .build();
        PSpan span = newSpan(event);

        SpanBo spanBo = grpcSpanBinder.newSpanBo(span, header, requestTime);
        Assertions.assertEquals(new ParentApplication("validId", 1000), spanBo.getParentApplication());
    }

    private PSpan newSpan(PAcceptEvent acceptEvent) {
        PTransactionId transactionId = PTransactionId.newBuilder()
                .setAgentId("agentId")
                .setAgentStartTime(1234)
                .setSequence(1)
                .build();

        PSpan.Builder spanBuilder = PSpan.newBuilder();

        spanBuilder.setTransactionId(transactionId);
        if (acceptEvent != null) {
            spanBuilder.setAcceptEvent(acceptEvent);
        }

        return spanBuilder.build();
    }

    @Test
    void bindSpanBo_root_node() {

        PSpan span = newSpan(null);

        SpanBo spanBo = grpcSpanBinder.newSpanBo(span, header, requestTime);
        Assertions.assertNull(spanBo.getParentApplication());

    }

    @Test
    void bindSpanBo_transactionId_v1() {
        PSpan span = newSpan(null);

        SpanBo spanBo = grpcSpanBinder.newSpanBo(span, header, requestTime);
        Assertions.assertEquals(new PinpointServerTraceId("agentId", 1234, 1), spanBo.getTransactionId());
    }

    @Test
    void bindSpanBo_transactionId_v2() {
        PSpan span = newSpan("AAECAwQFBgcICQoLDA0ODw", 2);

        SpanBo spanBo = grpcSpanBinder.newSpanBo(span, header, requestTime);
        Assertions.assertEquals(PinpointServerTraceIdV2.of("AAECAwQFBgcICQoLDA0ODw", 2), spanBo.getTransactionId());
    }

    @Test
    void bindSpanBo_transactionId_v2_malformed() {
        // rejected, not handled as V1
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> grpcSpanBinder.newSpanBo(newSpan("agentId", 2), header, requestTime));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> grpcSpanBinder.newSpanBo(newSpan("", 2), header, requestTime));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> grpcSpanBinder.newSpanBo(newSpan("AAECAwQFBgcICQoLDA0ODw", 3), header, requestTime));
    }

    @Test
    void bind_spanBoOfAnotherVersion() {
        // the version of the pSpan is 0(TRACE_V1)
        PSpan span = newSpan(null);
        SpanBo spanBo = new SpanBo(SpanVersion.TRACE_V3, TraceSourceType.PINPOINT, SpanOwner.from(header));

        // The trace time is set in the time unit of the spanBo version, so the versions have to be the same
        Assertions.assertThrows(IllegalArgumentException.class, () -> grpcSpanBinder.bind(spanBo, span, requestTime));
    }

    @Test
    void bind_spanChunkBoOfAnotherVersion() {
        PTransactionId transactionId = PTransactionId.newBuilder()
                .setAgentId("agentId")
                .setAgentStartTime(1234)
                .setSequence(1)
                .build();
        PSpanChunk spanChunk = PSpanChunk.newBuilder()
                .setVersion(SpanVersion.TRACE_V2)
                .setTransactionId(transactionId)
                .build();
        SpanChunkBo spanChunkBo = new SpanChunkBo(SpanVersion.TRACE_V3, TraceSourceType.PINPOINT, SpanOwner.from(header));

        // The key time is set in the time unit of the spanChunkBo version, so the versions have to be the same
        Assertions.assertThrows(IllegalArgumentException.class, () -> grpcSpanBinder.bind(spanChunkBo, spanChunk, requestTime));
    }

    private PSpan newSpan(String agentId, long agentStartTime) {
        PTransactionId transactionId = PTransactionId.newBuilder()
                .setAgentId(agentId)
                .setAgentStartTime(agentStartTime)
                .setSequence(0)
                .build();
        return PSpan.newBuilder().setTransactionId(transactionId).build();
    }
}
