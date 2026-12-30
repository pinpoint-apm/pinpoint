package com.navercorp.pinpoint.collector.sampler;

import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.trace.OtelServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BasicSpanSamplerTest {

    private final BasicSpanSampler sampler = new BasicSpanSampler();

    @Test
    void sample_v1() {
        assertThat(sampler.sample(newSpan(new PinpointServerTraceId("agentId", 1700000000000L, 7)))).isEqualTo(7);
    }

    @Test
    void sample_v2_sameAsOtel() {
        byte[] traceId = new byte[16];
        traceId[0] = 1;
        traceId[15] = 2;

        long v2 = sampler.sample(newSpan(new PinpointServerTraceIdV2(traceId)));
        long otel = sampler.sample(newSpan(new OtelServerTraceId(traceId)));

        // both can be in one trace, the sampling decision must be the same
        assertThat(v2).isEqualTo(otel);
    }

    private SpanBo newSpan(ServerTraceId traceId) {
        SpanBo spanBo = new SpanBo();
        spanBo.setTransactionId(traceId);
        return spanBo;
    }
}
