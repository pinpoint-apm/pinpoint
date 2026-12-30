package com.navercorp.pinpoint.common.server.trace;

import com.navercorp.pinpoint.common.PinpointConstants;
import com.navercorp.pinpoint.common.buffer.Buffer;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/**
 * 16 byte trace id created by a Pinpoint agent.
 * <p>
 * An agent carries it in the V1 transaction id format, {@code <base64url 22 chars>^<version>^<sequence>}.
 * The agentStartTime field holds the version instead of a time. The values in
 * [{@link #RESERVED_VERSION_MIN}, {@link #RESERVED_VERSION_MAX}] are reserved for the version,
 * since a real agentStartTime is epoch millis and never falls in this range.
 * <p>
 * It is a different type from {@link OtelServerTraceId} although both are 16 bytes,
 * so that a span of a Pinpoint agent and a span of OpenTelemetry stay distinguishable.
 */
public class PinpointServerTraceIdV2 implements ServerTraceId {
    public static final byte PREFIX_BYTE_SERVER_TRACE_ID = (byte) 4;
    public static final byte PREFIX_BYTE_APPLICATION_TRACE_INDEX = (byte) 5;

    public static final long RESERVED_VERSION_MIN = 1;
    public static final long RESERVED_VERSION_MAX = 255;
    public static final long VERSION = 2;

    public static final int TRACE_ID_LEN = PinpointConstants.OPENTELEMETRY_TRACE_ID_LEN;
    // base64url without padding of 16 bytes
    public static final int ENCODED_TRACE_ID_LEN = 22;

    private static final long TRANSACTION_SEQUENCE = 0;

    private final byte[] traceId;

    /**
     * @return true when the agentStartTime field of a transaction id holds a version, not a time
     */
    public static boolean isReservedVersion(long agentStartTime) {
        return agentStartTime >= RESERVED_VERSION_MIN && agentStartTime <= RESERVED_VERSION_MAX;
    }

    /**
     * @param encodedTraceId the agentId field of a transaction id
     * @param version        the agentStartTime field of a transaction id
     * @throws IllegalArgumentException when the version is not supported or the id is malformed.
     *                                  A malformed id is rejected, it is never handled as a V1 transaction id.
     */
    public static PinpointServerTraceIdV2 of(String encodedTraceId, long version) {
        if (version != VERSION) {
            throw new IllegalArgumentException("unsupported transactionId version:" + version);
        }
        return new PinpointServerTraceIdV2(decode(encodedTraceId));
    }

    public static PinpointServerTraceIdV2 of(byte[] traceIdBytes, int offset, int length) {
        return new PinpointServerTraceIdV2(Arrays.copyOfRange(traceIdBytes, offset, offset + length));
    }

    public static PinpointServerTraceIdV2 of(Buffer buffer) {
        return new PinpointServerTraceIdV2(buffer.readPadBytes(TRACE_ID_LEN));
    }

    private static byte[] decode(String encodedTraceId) {
        if (encodedTraceId == null || encodedTraceId.length() != ENCODED_TRACE_ID_LEN) {
            throw new IllegalArgumentException("invalid transactionId V2 length:" + encodedTraceId);
        }
        final byte[] encoded = encodedTraceId.getBytes(StandardCharsets.ISO_8859_1);
        final byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid transactionId V2:" + encodedTraceId);
        }
        // Only the canonical form is accepted, so that one id has one string.
        // The last char has 4 unused bits, which the decoder ignores.
        if (decoded.length != TRACE_ID_LEN || !Arrays.equals(encode(decoded), encoded)) {
            throw new IllegalArgumentException("invalid transactionId V2:" + encodedTraceId);
        }
        return decoded;
    }

    private static byte[] encode(byte[] traceId) {
        return Base64.getUrlEncoder().withoutPadding().encode(traceId);
    }

    public PinpointServerTraceIdV2(byte[] traceId) {
        Objects.requireNonNull(traceId, "traceId");
        if (traceId.length != TRACE_ID_LEN) {
            throw new IllegalArgumentException("invalid PinpointServerTraceIdV2 bytes length:" + traceId.length);
        }
        this.traceId = traceId;
    }

    @Override
    public byte[] getId() {
        return traceId;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        PinpointServerTraceIdV2 that = (PinpointServerTraceIdV2) o;
        return Arrays.equals(traceId, that.traceId);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(traceId);
    }

    /**
     * @return the same string as the agent writes to the header and the log
     */
    @Override
    public String toString() {
        return new String(encode(traceId), StandardCharsets.ISO_8859_1)
                + PinpointServerTraceId.DELIMITER + VERSION
                + PinpointServerTraceId.DELIMITER + TRANSACTION_SEQUENCE;
    }
}
