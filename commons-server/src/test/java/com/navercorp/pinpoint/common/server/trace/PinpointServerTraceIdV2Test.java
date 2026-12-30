package com.navercorp.pinpoint.common.server.trace;

import com.navercorp.pinpoint.common.buffer.AutomaticBuffer;
import com.navercorp.pinpoint.common.buffer.Buffer;
import com.navercorp.pinpoint.common.buffer.FixedBuffer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PinpointServerTraceIdV2Test {

    // base64url of the bytes 0x00 ~ 0x0f
    private static final String ENCODED = "AAECAwQFBgcICQoLDA0ODw";

    private byte[] traceIdBytes() {
        byte[] bytes = new byte[16];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }

    @Test
    void isReservedVersion() {
        assertThat(PinpointServerTraceIdV2.isReservedVersion(0)).isFalse();
        assertThat(PinpointServerTraceIdV2.isReservedVersion(-1)).isFalse();
        assertThat(PinpointServerTraceIdV2.isReservedVersion(1)).isTrue();
        assertThat(PinpointServerTraceIdV2.isReservedVersion(2)).isTrue();
        assertThat(PinpointServerTraceIdV2.isReservedVersion(255)).isTrue();
        assertThat(PinpointServerTraceIdV2.isReservedVersion(256)).isFalse();
        assertThat(PinpointServerTraceIdV2.isReservedVersion(System.currentTimeMillis())).isFalse();
    }

    @Test
    void of_string() {
        PinpointServerTraceIdV2 traceId = PinpointServerTraceIdV2.of(ENCODED, 2);

        assertThat(traceId.getId()).isEqualTo(traceIdBytes());
        assertThat(traceId).hasToString(ENCODED + "^2^0");
    }

    @Test
    void of_string_unknownVersion() {
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of(ENCODED, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of(ENCODED, 3))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void of_string_malformed() {
        // length
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of("agentId", 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of("", 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of(null, 2))
                .isInstanceOf(IllegalArgumentException.class);
        // not a base64url char
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of("AAECAwQFBgcICQoLDA0OD.", 2))
                .isInstanceOf(IllegalArgumentException.class);
        // padding
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of("AAECAwQFBgcICQoLDA0O==", 2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void of_string_nonCanonical() {
        // 'x' has the same upper 2 bits as 'w', the lower 4 bits are unused
        assertThatThrownBy(() -> PinpointServerTraceIdV2.of("AAECAwQFBgcICQoLDA0ODx", 2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void equalsAndType() {
        ServerTraceId v2 = new PinpointServerTraceIdV2(traceIdBytes());
        ServerTraceId otel = new OtelServerTraceId(traceIdBytes());

        assertThat(v2).isEqualTo(new PinpointServerTraceIdV2(traceIdBytes()));
        assertThat(v2).isNotEqualTo(otel);
        assertThat(ServerTraceId.isOpenTelemetry(v2)).isFalse();
    }

    @Test
    void serverTraceId_encode() {
        ServerTraceId v2 = new PinpointServerTraceIdV2(traceIdBytes());

        Buffer buffer = new AutomaticBuffer();
        ServerTraceId.encodeServerTraceId(buffer, v2);
        byte[] bytes = buffer.getBuffer();
        assertThat(bytes).hasSize(17);
        assertThat(bytes[0]).isEqualTo(PinpointServerTraceIdV2.PREFIX_BYTE_SERVER_TRACE_ID);

        ServerTraceId decoded = ServerTraceId.decodeServerTraceId(new FixedBuffer(bytes));
        assertThat(decoded).isEqualTo(v2).isInstanceOf(PinpointServerTraceIdV2.class);
    }

    @Test
    void applicationTraceIndexQualifier() {
        ServerTraceId v2 = new PinpointServerTraceIdV2(traceIdBytes());

        byte[] bytes = ServerTraceId.encodeApplicationTraceIndexQualifier(v2);
        assertThat(bytes).hasSize(17);
        assertThat(bytes[0]).isEqualTo(PinpointServerTraceIdV2.PREFIX_BYTE_APPLICATION_TRACE_INDEX);

        ServerTraceId decoded = ServerTraceId.decodeApplicationTraceIndexQualifier(bytes, 0, bytes.length);
        assertThat(decoded).isEqualTo(v2).isInstanceOf(PinpointServerTraceIdV2.class);
    }

    @Test
    void applicationTraceIndexQualifier_otel() {
        ServerTraceId otel = new OtelServerTraceId(traceIdBytes());

        byte[] bytes = ServerTraceId.encodeApplicationTraceIndexQualifier(otel);
        ServerTraceId decoded = ServerTraceId.decodeApplicationTraceIndexQualifier(bytes, 0, bytes.length);
        assertThat(decoded).isEqualTo(otel).isInstanceOf(OtelServerTraceId.class);
    }
}
