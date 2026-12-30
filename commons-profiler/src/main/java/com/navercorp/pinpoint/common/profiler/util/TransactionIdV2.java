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

package com.navercorp.pinpoint.common.profiler.util;

import com.navercorp.pinpoint.common.util.BytesUtils;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * 16 byte transaction id.
 * <p>
 * It is carried in the V1 format, {@code <base64url 22 chars>^<version>^<sequence>},
 * so that an agent that only knows the V1 format reads and propagates it as it is.
 * <pre>
 * agentId field        = base64url of the 16 bytes, 22 chars
 * agentStartTime field = {@link #VERSION}
 * sequence field       = 0
 * </pre>
 * The values in [{@link #RESERVED_VERSION_MIN}, {@link #RESERVED_VERSION_MAX}] of the agentStartTime field
 * are reserved for the version. A real agentStartTime is epoch millis and never falls in this range.
 */
public class TransactionIdV2 implements TransactionId {

    public static final long RESERVED_VERSION_MIN = 1;
    public static final long RESERVED_VERSION_MAX = 255;
    public static final long VERSION = 2;

    private static final int TRACE_ID_LENGTH = 16;
    private static final int ENCODED_TRACE_ID_LENGTH = 22;
    private static final long TRANSACTION_SEQUENCE = 0;

    private final long high;
    private final long low;

    private String encodedTraceId;
    private String cache;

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
    public static TransactionIdV2 of(String encodedTraceId, long version) {
        if (version != VERSION) {
            throw new IllegalArgumentException("unsupported transactionId version:" + version);
        }
        if (encodedTraceId == null || encodedTraceId.length() != ENCODED_TRACE_ID_LENGTH) {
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
        if (decoded.length != TRACE_ID_LENGTH || !Arrays.equals(encode(decoded), encoded)) {
            throw new IllegalArgumentException("invalid transactionId V2:" + encodedTraceId);
        }
        final long high = BytesUtils.bytesToLong(decoded, 0);
        final long low = BytesUtils.bytesToLong(decoded, BytesUtils.LONG_BYTE_LENGTH);
        final TransactionIdV2 transactionId = new TransactionIdV2(high, low);
        transactionId.encodedTraceId = encodedTraceId;
        return transactionId;
    }

    private static byte[] encode(byte[] traceId) {
        return Base64.getUrlEncoder().withoutPadding().encode(traceId);
    }

    public TransactionIdV2(long high, long low) {
        this.high = high;
        this.low = low;
    }

    /**
     * @return the high 8 bytes of the 16 byte id
     */
    public long getHigh() {
        return high;
    }

    /**
     * @return the low 8 bytes of the 16 byte id
     */
    public long getLow() {
        return low;
    }

    /**
     * @return base64url of the 16 byte id, not an agentId
     */
    @Override
    public String getAgentId() {
        if (encodedTraceId == null) {
            final byte[] bytes = new byte[TRACE_ID_LENGTH];
            BytesUtils.writeLong(high, bytes, 0);
            BytesUtils.writeLong(low, bytes, BytesUtils.LONG_BYTE_LENGTH);
            encodedTraceId = new String(encode(bytes), StandardCharsets.ISO_8859_1);
        }
        return encodedTraceId;
    }

    /**
     * @return {@link #VERSION}, not a time
     */
    @Override
    public long getAgentStartTime() {
        return VERSION;
    }

    @Override
    public long getTransactionSequence() {
        return TRANSACTION_SEQUENCE;
    }

    @Override
    public String getId() {
        if (cache == null) {
            cache = TransactionIdUtils.formatString(getAgentId(), VERSION, TRANSACTION_SEQUENCE);
        }
        return cache;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        TransactionIdV2 that = (TransactionIdV2) o;
        return high == that.high && low == that.low;
    }

    @Override
    public int hashCode() {
        int result = Long.hashCode(high);
        result = 31 * result + Long.hashCode(low);
        return result;
    }

    @Override
    public String toString() {
        return getId();
    }
}
