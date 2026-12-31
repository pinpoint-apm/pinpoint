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

package com.navercorp.pinpoint.common.server.bo.serializer.trace.v2;

import com.navercorp.pinpoint.common.buffer.Buffer;
import com.navercorp.pinpoint.common.buffer.FixedBuffer;
import com.navercorp.pinpoint.common.server.bo.BasicSpan;
import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.bo.SpanChunkBo;
import com.navercorp.pinpoint.common.server.bo.SpanOwner;
import com.navercorp.pinpoint.common.server.bo.TraceSourceType;
import com.navercorp.pinpoint.common.server.trace.OtelServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceIdV2;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.common.server.uid.LazyServiceNameFactory;
import com.navercorp.pinpoint.common.server.uid.ServiceNameResolver;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.io.SpanVersion;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Focused tests for {@link SpanDecoderV0#decode} type-byte dispatch.
 * End-to-end round-trip is covered by {@code SpanEncoderTest}; this class targets
 * the dispatch logic and the {@link TraceSourceType} assignment in isolation.
 */
class SpanDecoderV0Test {

    private final SpanEncoderV0 encoder = new SpanEncoderV0(new SpanHeaderFactory(false));
    private final SpanDecoderV0 decoder = new SpanDecoderV0();

    @Test
    void decode_typeSpan_assignsPinpointSource() {
        SpanBo input = newMinimalSpan(TraceSourceType.PINPOINT);
        BasicSpan decoded = roundTripSpan(input);

        assertThat(decoded).isInstanceOf(SpanBo.class);
        assertThat(decoded.getTraceSourceType()).isEqualTo(TraceSourceType.PINPOINT);
    }

    @Test
    void decode_typeOtelSpan_assignsOpentelemetrySource() {
        SpanBo input = newMinimalSpan(TraceSourceType.OPENTELEMETRY);
        BasicSpan decoded = roundTripSpan(input);

        assertThat(decoded).isInstanceOf(SpanBo.class);
        assertThat(decoded.getTraceSourceType()).isEqualTo(TraceSourceType.OPENTELEMETRY);
    }

    @Test
    void decode_typeSpanChunk_assignsPinpointSource() {
        SpanChunkBo input = newMinimalSpanChunk(TraceSourceType.PINPOINT);
        BasicSpan decoded = roundTripSpanChunk(input);

        assertThat(decoded).isInstanceOf(SpanChunkBo.class);
        assertThat(decoded.getTraceSourceType()).isEqualTo(TraceSourceType.PINPOINT);
    }

    @Test
    void decode_typeOtelSpanChunk_assignsOpentelemetrySource() {
        SpanChunkBo input = newMinimalSpanChunk(TraceSourceType.OPENTELEMETRY);
        BasicSpan decoded = roundTripSpanChunk(input);

        assertThat(decoded).isInstanceOf(SpanChunkBo.class);
        assertThat(decoded.getTraceSourceType()).isEqualTo(TraceSourceType.OPENTELEMETRY);
    }

    @Test
    void decode_16bytesRow_sourceDecidesTransactionIdType() {
        // OpenTelemetry and Pinpoint V2 share the row, the row key decoder returns an OtelServerTraceId for both
        byte[] traceId = new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
        ServerTraceId rowKey = new OtelServerTraceId(traceId);
        ServerTraceId v2 = new PinpointServerTraceIdV2(traceId);

        assertThat(roundTripSpan(newMinimalSpan(TraceSourceType.PINPOINT), rowKey).getTransactionId()).isEqualTo(v2);
        assertThat(roundTripSpanChunk(newMinimalSpanChunk(TraceSourceType.PINPOINT), rowKey).getTransactionId()).isEqualTo(v2);
        assertThat(roundTripSpan(newMinimalSpan(TraceSourceType.OPENTELEMETRY), rowKey).getTransactionId()).isEqualTo(rowKey);
        assertThat(roundTripSpanChunk(newMinimalSpanChunk(TraceSourceType.OPENTELEMETRY), rowKey).getTransactionId()).isEqualTo(rowKey);
    }

    @Test
    void decode_typeSpanUid_roundTripsServiceUid() {
        SpanEncoderV0 uidEncoder = new SpanEncoderV0(new SpanHeaderFactory(true));
        ServiceUid serviceUid = ServiceUid.of(100);

        SpanBo input = newMinimalSpan(TraceSourceType.PINPOINT);
        input.getSpanOwner().setServiceUid(() -> serviceUid);
        BasicSpan decoded = roundTripSpan(uidEncoder, input);

        assertThat(decoded).isInstanceOf(SpanBo.class);
        assertThat(decoded.getTraceSourceType()).isEqualTo(TraceSourceType.PINPOINT);
        assertThat(decoded.getServiceUid()).isEqualTo(serviceUid);
        // fields around the front-loaded serviceUid layout survive the reorder
        assertThat(decoded.getSpanId()).isEqualTo(input.getSpanId());
        assertThat(decoded.getApplicationName()).isEqualTo(input.getApplicationName());
        assertThat(decoded.getAgentId()).isEqualTo(input.getAgentId());
    }

    @Test
    void decode_fullRangeServiceUid_roundTrips() {
        // serviceUid is a full-range random int; the fixed 4-byte layout must survive
        // values that a varint would have widened (or a narrower read would truncate).
        SpanEncoderV0 uidEncoder = new SpanEncoderV0(new SpanHeaderFactory(true));
        for (int uid : new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE, 0x12345678}) {
            ServiceUid serviceUid = ServiceUid.of(uid);

            SpanBo input = newMinimalSpan(TraceSourceType.PINPOINT);
            input.getSpanOwner().setServiceUid(() -> serviceUid);
            BasicSpan decoded = roundTripSpan(uidEncoder, input);

            assertThat(decoded.getServiceUid()).isEqualTo(serviceUid);
        }
    }

    @Test
    void decode_typeOtelSpanChunkUid_roundTripsServiceUid() {
        SpanEncoderV0 uidEncoder = new SpanEncoderV0(new SpanHeaderFactory(true));
        ServiceUid serviceUid = ServiceUid.of(-100);

        SpanChunkBo input = newMinimalSpanChunk(TraceSourceType.OPENTELEMETRY);
        input.getSpanOwner().setServiceUid(() -> serviceUid);
        BasicSpan decoded = roundTripSpanChunk(uidEncoder, input);

        assertThat(decoded).isInstanceOf(SpanChunkBo.class);
        assertThat(decoded.getTraceSourceType()).isEqualTo(TraceSourceType.OPENTELEMETRY);
        assertThat(decoded.getServiceUid()).isEqualTo(serviceUid);
    }

    @Test
    void decode_serviceUidDisabled_keepsDefaultServiceUid() {
        SpanBo input = newMinimalSpan(TraceSourceType.PINPOINT);
        input.getSpanOwner().setServiceUid(() -> ServiceUid.of(100));
        BasicSpan decoded = roundTripSpan(input);

        // the plain SPAN qualifier does not carry a serviceUid
        assertThat(decoded.getServiceUid()).isEqualTo(ServiceUid.DEFAULT);
    }

    @Test
    void decode_typeSpanUid_resolvesServiceNameLazily() {
        SpanEncoderV0 uidEncoder = new SpanEncoderV0(new SpanHeaderFactory(true));

        SpanDecodingContext rowContext = newRowContext(uid -> "service-" + uid.getUid());
        BasicSpan decoded = decodeWith(uidEncoder, decoder, rowContext, newUidSpan(100));

        // serviceName is not stored in the qualifier; it resolves from the serviceUid
        assertThat(decoded.getServiceName()).isEqualTo("service-100");
    }

    @Test
    void decode_serviceUidLayout_defaultFactory_keepsDefaultServiceName() {
        SpanEncoderV0 uidEncoder = new SpanEncoderV0(new SpanHeaderFactory(true));

        SpanBo input = newMinimalSpan(TraceSourceType.PINPOINT);
        input.getSpanOwner().setServiceUid(() -> ServiceUid.of(100));
        // context without an explicit factory (e.g. collector side): DEFAULT name for every uid
        BasicSpan decoded = roundTripSpan(uidEncoder, input);

        assertThat(decoded.getServiceName()).isEqualTo(ServiceUid.DEFAULT_SERVICE_UID_NAME);
    }

    @Test
    void decode_sameRow_sameServiceUid_resolvesOnce() {
        SpanEncoderV0 uidEncoder = new SpanEncoderV0(new SpanHeaderFactory(true));
        AtomicInteger resolveCount = new AtomicInteger();

        // one context = one row; both spans carry the same serviceUid
        SpanDecodingContext rowContext = newRowContext(uid -> {
            resolveCount.incrementAndGet();
            return "service-" + uid.getUid();
        });
        BasicSpan first = decodeWith(uidEncoder, decoder, rowContext, newUidSpan(100));
        BasicSpan second = decodeWith(uidEncoder, decoder, rowContext, newUidSpan(100));

        assertThat(first.getServiceName()).isEqualTo("service-100");
        assertThat(second.getServiceName()).isEqualTo("service-100");
        // row-local cache shares one memoizing supplier across the row's spans
        assertThat(resolveCount).hasValue(1);
    }

    @Test
    void decode_sameRow_distinctServiceUids_resolveSeparately() {
        SpanEncoderV0 uidEncoder = new SpanEncoderV0(new SpanHeaderFactory(true));
        AtomicInteger resolveCount = new AtomicInteger();

        SpanDecodingContext rowContext = newRowContext(uid -> {
            resolveCount.incrementAndGet();
            return "service-" + uid.getUid();
        });
        BasicSpan first = decodeWith(uidEncoder, decoder, rowContext, newUidSpan(100));
        BasicSpan second = decodeWith(uidEncoder, decoder, rowContext, newUidSpan(200));

        assertThat(first.getServiceName()).isEqualTo("service-100");
        assertThat(second.getServiceName()).isEqualTo("service-200");
        assertThat(resolveCount).hasValue(2);
    }

    @Test
    void decode_plainLayout_doesNotConsultResolver() {
        SpanDecodingContext rowContext = newRowContext(uid -> {
            throw new AssertionError("resolver must not be consulted for a non-UID qualifier");
        });

        SpanBo input = newMinimalSpan(TraceSourceType.PINPOINT);
        BasicSpan decoded = decodeWith(encoder, decoder, rowContext, input);

        assertThat(decoded.getServiceName()).isEqualTo(ServiceUid.DEFAULT_SERVICE_UID_NAME);
    }

    @Test
    void decode_unknownType_throws() {
        Buffer qualifier = new FixedBuffer(1);
        qualifier.putByte((byte) 99);
        qualifier.setOffset(0);
        Buffer value = new FixedBuffer(new byte[]{0});

        SpanDecodingContext ctx = new SpanDecodingContext(newTransactionId());

        assertThatThrownBy(() -> decoder.decode(qualifier, value, ctx))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void readSpanValue_spanOfAnotherVersion_throws() {
        // TRACE_V2
        SpanBo input = newMinimalSpan(TraceSourceType.PINPOINT);
        Buffer value = wrap(encoder.encodeSpanColumnValue(new SpanEncodingContext<>(input)));

        // The version decides the time unit of the span, so the column value is read only into a span of its version
        SpanBo span = new SpanBo(SpanVersion.TRACE_V3, TraceSourceType.PINPOINT, new SpanOwner());
        span.setCollectorAcceptTime(input.getCollectorAcceptTime());
        SpanDecodingContext decCtx = new SpanDecodingContext(newTransactionId());

        assertThatThrownBy(() -> decoder.readSpanValue(value, span, decCtx))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("version mismatch");
    }

    private SpanBo newMinimalSpan(TraceSourceType type) {
        SpanOwner spanOwner = new SpanOwner();
        spanOwner.setAgentId("agent");
        spanOwner.setApplicationName("app");
        spanOwner.setAgentStartTime(100L);

        SpanBo span = new SpanBo(SpanVersion.TRACE_V2, type, spanOwner);
        span.setSpanId(1L);
        span.setParentSpanId(-1L);
        span.setServiceType((short) 1000);
        span.setTraceTime(System.currentTimeMillis(), 0, TimeUnit.MILLISECONDS);
        span.setCollectorAcceptTime(System.currentTimeMillis());
        return span;
    }

    private SpanChunkBo newMinimalSpanChunk(TraceSourceType type) {
        SpanOwner spanOwner = new SpanOwner();
        spanOwner.setAgentId("agent");
        spanOwner.setApplicationName("app");
        spanOwner.setAgentStartTime(100L);

        SpanChunkBo chunk = new SpanChunkBo(type, spanOwner);
        chunk.setSpanId(1L);
        chunk.setCollectorAcceptTime(System.currentTimeMillis());
        return chunk;
    }

    private BasicSpan roundTripSpan(SpanBo input) {
        return roundTripSpan(encoder, input);
    }

    private BasicSpan roundTripSpan(SpanEncoderV0 encoder, SpanBo input) {
        return roundTripSpan(encoder, input, newTransactionId());
    }

    private BasicSpan roundTripSpan(SpanBo input, ServerTraceId rowKey) {
        return roundTripSpan(encoder, input, rowKey);
    }

    private BasicSpan roundTripSpan(SpanEncoderV0 encoder, SpanBo input, ServerTraceId rowKey) {
        SpanDecodingContext decCtx = new SpanDecodingContext(rowKey);
        return decodeWith(encoder, decoder, decCtx, input);
    }

    private SpanDecodingContext newRowContext(ServiceNameResolver resolver) {
        SpanDecodingContext rowContext = new SpanDecodingContext(newTransactionId());
        rowContext.setServiceNameFactory(new LazyServiceNameFactory(resolver));
        return rowContext;
    }

    private BasicSpan decodeWith(SpanEncoderV0 encoder, SpanDecoderV0 decoder, SpanDecodingContext decCtx, SpanBo input) {
        SpanEncodingContext<SpanBo> encCtx = new SpanEncodingContext<>(input);
        Buffer qualifier = wrap(encoder.encodeSpanQualifier(encCtx));
        Buffer value = wrap(encoder.encodeSpanColumnValue(encCtx));

        decCtx.setCollectorAcceptedTime(input.getCollectorAcceptTime());
        return decoder.decode(qualifier, value, decCtx);
    }

    private SpanBo newUidSpan(int uid) {
        SpanBo span = newMinimalSpan(TraceSourceType.PINPOINT);
        span.getSpanOwner().setServiceUid(() -> ServiceUid.of(uid));
        return span;
    }

    private BasicSpan roundTripSpanChunk(SpanChunkBo input) {
        return roundTripSpanChunk(encoder, input);
    }

    private BasicSpan roundTripSpanChunk(SpanEncoderV0 encoder, SpanChunkBo input) {
        return roundTripSpanChunk(encoder, input, newTransactionId());
    }

    private BasicSpan roundTripSpanChunk(SpanChunkBo input, ServerTraceId rowKey) {
        return roundTripSpanChunk(encoder, input, rowKey);
    }

    private BasicSpan roundTripSpanChunk(SpanEncoderV0 encoder, SpanChunkBo input, ServerTraceId rowKey) {
        SpanEncodingContext<SpanChunkBo> encCtx = new SpanEncodingContext<>(input);
        Buffer qualifier = wrap(encoder.encodeSpanChunkQualifier(encCtx));
        Buffer value = wrap(encoder.encodeSpanChunkColumnValue(encCtx));

        SpanDecodingContext decCtx = new SpanDecodingContext(rowKey);
        decCtx.setCollectorAcceptedTime(input.getCollectorAcceptTime());
        return decoder.decode(qualifier, value, decCtx);
    }

    private Buffer wrap(ByteBuffer byteBuffer) {
        byte[] bytes = new byte[byteBuffer.remaining()];
        byteBuffer.get(bytes);
        return new FixedBuffer(bytes);
    }

    private ServerTraceId newTransactionId() {
        return new PinpointServerTraceId("agent", 100L, 1L);
    }
}
