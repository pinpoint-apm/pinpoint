package com.navercorp.pinpoint.common.server.bo.serializer.trace.v2;

import com.navercorp.pinpoint.common.server.bo.TraceSourceType;
import com.navercorp.pinpoint.common.server.trace.OtelServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpanDecodingContextTest {

    @Test
    void getTransactionId_16bytesRow() {
        byte[] traceId = new byte[16];
        traceId[15] = 1;
        // the row key decoder returns OtelServerTraceId for a 16 byte row key
        SpanDecodingContext context = new SpanDecodingContext(new OtelServerTraceId(traceId));

        ServerTraceId otel = context.getTransactionId(TraceSourceType.OPENTELEMETRY);
        assertThat(otel).isEqualTo(new OtelServerTraceId(traceId));

        ServerTraceId pinpoint = context.getTransactionId(TraceSourceType.PINPOINT);
        assertThat(pinpoint).isEqualTo(new PinpointServerTraceIdV2(traceId));
        assertThat(context.getTransactionId(TraceSourceType.PINPOINT)).isSameAs(pinpoint);
    }

    @Test
    void getTransactionId_v1Row() {
        ServerTraceId v1 = new PinpointServerTraceId("agentId", 1700000000000L, 3);
        SpanDecodingContext context = new SpanDecodingContext(v1);

        assertThat(context.getTransactionId(TraceSourceType.PINPOINT)).isSameAs(v1);
    }
}
