package com.navercorp.pinpoint.common.server.trace;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServerTraceIdTest {

    @Test
    void isOpenTelemetry_otel() {
        ServerTraceId traceId = new OtelServerTraceId(new byte[16]);
        assertThat(ServerTraceId.isOpenTelemetry(traceId)).isTrue();
    }

    @Test
    void isOpenTelemetry_pinpoint() {
        ServerTraceId traceId = new PinpointServerTraceId("test", 1L, 2L);
        assertThat(ServerTraceId.isOpenTelemetry(traceId)).isFalse();
    }

    @Test
    void isOpenTelemetry_null() {
        assertThat(ServerTraceId.isOpenTelemetry(null)).isFalse();
    }

    @Test
    void of_string_v1() {
        ServerTraceId traceId = ServerTraceId.of("agentId^1700000000000^3");
        assertThat(traceId).isEqualTo(new PinpointServerTraceId("agentId", 1700000000000L, 3));
    }

    @Test
    void of_string_v1_22chars() {
        // the agentId has the shape of a V2 id, the agentStartTime decides the type
        ServerTraceId traceId = ServerTraceId.of("AAECAwQFBgcICQoLDA0ODw^1700000000000^3");
        assertThat(traceId).isInstanceOf(PinpointServerTraceId.class);
    }

    @Test
    void of_string_v2() {
        ServerTraceId traceId = ServerTraceId.of("AAECAwQFBgcICQoLDA0ODw^2^0");
        assertThat(traceId).isInstanceOf(PinpointServerTraceIdV2.class);
        assertThat(traceId).hasToString("AAECAwQFBgcICQoLDA0ODw^2^0");
    }

    @Test
    void of_string_v2_malformed() {
        assertThatThrownBy(() -> ServerTraceId.of("agentId^2^0"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ServerTraceId.of("AAECAwQFBgcICQoLDA0ODw^3^0"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void of_string_otel() {
        ServerTraceId traceId = ServerTraceId.of("000102030405060708090a0b0c0d0e0f");
        assertThat(traceId).isInstanceOf(OtelServerTraceId.class);
    }

    @Test
    void ofTransactionId_v1() {
        ServerTraceId traceId = ServerTraceId.ofTransactionId("agentId", 1700000000000L, 3, "spanAgentId");
        assertThat(traceId).isEqualTo(new PinpointServerTraceId("agentId", 1700000000000L, 3));
    }

    @Test
    void ofTransactionId_v1_defaultAgentId() {
        ServerTraceId traceId = ServerTraceId.ofTransactionId("", 1700000000000L, 3, "spanAgentId");
        assertThat(traceId).isEqualTo(new PinpointServerTraceId("spanAgentId", 1700000000000L, 3));
    }

    @Test
    void ofTransactionId_v1_startTimeZero() {
        ServerTraceId traceId = ServerTraceId.ofTransactionId("AAECAwQFBgcICQoLDA0ODw", 0, 3, "spanAgentId");
        assertThat(traceId).isInstanceOf(PinpointServerTraceId.class);
    }

    @Test
    void ofTransactionId_v2() {
        // the sequence is not a part of the id
        ServerTraceId traceId = ServerTraceId.ofTransactionId("AAECAwQFBgcICQoLDA0ODw", 2, 7, "spanAgentId");
        assertThat(traceId).isEqualTo(PinpointServerTraceIdV2.of("AAECAwQFBgcICQoLDA0ODw", 2));
    }

    @Test
    void ofTransactionId_v2_malformed() {
        // rejected, not handled as V1
        assertThatThrownBy(() -> ServerTraceId.ofTransactionId("agentId", 2, 0, "spanAgentId"))
                .isInstanceOf(IllegalArgumentException.class);
        // the default agentId is not used for V2
        assertThatThrownBy(() -> ServerTraceId.ofTransactionId("", 2, 0, "AAECAwQFBgcICQoLDA0ODw"))
                .isInstanceOf(IllegalArgumentException.class);
        // unknown version
        assertThatThrownBy(() -> ServerTraceId.ofTransactionId("AAECAwQFBgcICQoLDA0ODw", 1, 0, "spanAgentId"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ServerTraceId.ofTransactionId("AAECAwQFBgcICQoLDA0ODw", 255, 0, "spanAgentId"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
