/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.common.server.bo.serializer.trace.v2;

import com.navercorp.pinpoint.common.hbase.wd.ByteHasher;
import com.navercorp.pinpoint.common.hbase.wd.RowKeyDistributor;
import com.navercorp.pinpoint.common.server.bo.serializer.RowKeyEncoder;
import com.navercorp.pinpoint.common.server.trace.OtelServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;

import java.util.Objects;

/**
 * @author Woonduk Kang(emeroad)
 */
public class TraceRowKeyEncoderV2 implements RowKeyEncoder<ServerTraceId> {

    private final ByteHasher byteHasher;
    private final ByteHasher otelByteHasher;

    public TraceRowKeyEncoderV2(RowKeyDistributor rowKeyDistributor, RowKeyDistributor otelRowKeyDistributor) {
        Objects.requireNonNull(rowKeyDistributor, "rowKeyDistributor");
        Objects.requireNonNull(otelRowKeyDistributor, "otelRowKeyDistributor");
        this.byteHasher = rowKeyDistributor.getByteHasher();
        this.otelByteHasher = otelRowKeyDistributor.getByteHasher();
    }

    public byte[] encodeRowKey(ServerTraceId transactionId) {
        return encodeRowKey(byteHasher.getSaltKey().size(), transactionId);
    }

    @Override
    public byte[] encodeRowKey(int saltKeySize, ServerTraceId serverTraceId) {
        Objects.requireNonNull(serverTraceId, "serverTraceId");

        if (serverTraceId instanceof PinpointServerTraceId pinpointServerTraceId) {
            byte[] rowKey = PinpointTraceRowKeyCodec.encode(saltKeySize, pinpointServerTraceId);
            if (saltKeySize == 0) {
                return rowKey;
            }
            return byteHasher.writeSaltKey(rowKey);
        }

        if (serverTraceId instanceof OtelServerTraceId otelServerTraceId) {
            byte[] rowKey = OtelTraceRowKeyCodec.encode(otelServerTraceId);
            return otelByteHasher.writeSaltKey(rowKey);
        }

        if (serverTraceId instanceof PinpointServerTraceIdV2 pinpointServerTraceIdV2) {
            // same row as the OpenTelemetry span of the same trace id
            byte[] rowKey = OtelTraceRowKeyCodec.encode(pinpointServerTraceIdV2.getId());
            return otelByteHasher.writeSaltKey(rowKey);
        }
        throw new IllegalStateException("Unsupported ServerTraceId:" + serverTraceId);
    }
}
