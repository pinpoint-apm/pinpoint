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

package com.navercorp.pinpoint.common.server.bo.serializer.trace.v2;

import com.navercorp.pinpoint.common.buffer.Buffer;
import com.navercorp.pinpoint.common.server.bo.AnnotationBo;
import com.navercorp.pinpoint.common.server.bo.AnnotationTranscoder;
import com.navercorp.pinpoint.common.server.bo.AttributeBo;
import com.navercorp.pinpoint.common.server.bo.AttributeTranscoder;
import com.navercorp.pinpoint.common.server.bo.BasicSpan;
import com.navercorp.pinpoint.common.server.bo.ExceptionInfo;
import com.navercorp.pinpoint.common.server.bo.LocalAsyncIdBo;
import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.bo.SpanChunkBo;
import com.navercorp.pinpoint.common.server.bo.SpanEventBo;
import com.navercorp.pinpoint.common.server.bo.SpanOwner;
import com.navercorp.pinpoint.common.server.bo.filter.SequenceSpanEventFilter;
import com.navercorp.pinpoint.common.server.bo.filter.SpanEventFilter;
import com.navercorp.pinpoint.common.server.bo.serializer.trace.v2.bitfield.SpanBitField;
import com.navercorp.pinpoint.common.server.bo.serializer.trace.v2.bitfield.SpanEventBitField;
import com.navercorp.pinpoint.common.server.bo.serializer.trace.v2.bitfield.SpanEventQualifierBitField;
import com.navercorp.pinpoint.common.server.io.AnnotationWriter;
import com.navercorp.pinpoint.common.server.io.SpanEventWriter;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.common.server.uid.FixedServiceUid;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.io.SpanVersion;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * @author Woonduk Kang(emeroad)
 */
public class SpanDecoderV0 implements SpanDecoder {

    private final Logger logger = LogManager.getLogger(this.getClass());

    private static final SequenceSpanEventFilter SEQUENCE_SPAN_EVENT_FILTER = new SequenceSpanEventFilter(SequenceSpanEventFilter.MAX_SEQUENCE);

    private static final AnnotationDecoder annotationDecoder = new AnnotationDecoder();
    private static final AttributeTranscoder attributeTranscoder = new AttributeTranscoder();

    @Override
    public BasicSpan decode(Buffer qualifier, Buffer columnValue, SpanDecodingContext decodingContext) {
        final byte type = qualifier.readByte();

        final SpanHeader header = SpanHeader.of(type);
        if (header == null) {
            throw new IllegalStateException("Unknown span qualifier type: " + Byte.toUnsignedInt(type));
        }
        if (header.isSpanChunk()) {
            return readSpanChunk(qualifier, columnValue, decodingContext, header);
        }
        return readSpan(qualifier, columnValue, decodingContext, header);
    }

    private SpanChunkBo readSpanChunk(Buffer qualifier, Buffer columnValue, SpanDecodingContext decodingContext,
                                      SpanHeader header) {
        // The span chunk is created with the version, the first byte of the column value.
        // getByte() does not move the read position: the version is consumed by readSpanChunkValue()
        final byte version = columnValue.getByte(0);
        final SpanChunkBo spanChunk = new SpanChunkBo(version, header.getTraceSourceType(), new SpanOwner());

        final ServerTraceId transactionId = decodingContext.getTransactionId(header.getTraceSourceType());
        spanChunk.setTransactionId(transactionId);
        spanChunk.setCollectorAcceptTime(decodingContext.getCollectorAcceptedTime());


        readQualifier(spanChunk, qualifier, decodingContext, header);

        readSpanChunkValue(columnValue, spanChunk, decodingContext);

        return spanChunk;
    }


    private SpanBo readSpan(Buffer qualifier, Buffer columnValue, SpanDecodingContext decodingContext,
                            SpanHeader header) {
        // The span is created with the version, the first byte of the column value.
        // getByte() does not move the read position: the version is consumed by readSpanValue()
        final byte version = columnValue.getByte(0);
        final SpanBo span = new SpanBo(version, header.getTraceSourceType(), new SpanOwner());

        final ServerTraceId transactionId = decodingContext.getTransactionId(header.getTraceSourceType());
        span.setTransactionId(transactionId);
        span.setCollectorAcceptTime(decodingContext.getCollectorAcceptedTime());

        readQualifier(span, qualifier, decodingContext, header);

        readSpanValue(columnValue, span, decodingContext);

        return span;
    }

    private void readSpanChunkValue(Buffer buffer, SpanChunkBo spanChunk, SpanDecodingContext decodingContext) {
        final byte version = buffer.readByte();

        long spanEventBaseTimeNanos = 0;
        if (version == SpanVersion.TRACE_V3) {
            // keyTime is an absolute epoch-nanos value; it does not depend on collectorAcceptTime.
            final long keyTime = buffer.readVLong();
            spanChunk.setTraceTime(keyTime, TimeUnit.NANOSECONDS);
            spanEventBaseTimeNanos = keyTime;
        } else if (version == SpanVersion.TRACE_V2) {
            final long keyTime = buffer.readVLong();
            spanChunk.setTraceTime(keyTime, TimeUnit.MILLISECONDS);
        }

        readSpanEvent(spanChunk::addSpanEvent, buffer, decodingContext, SEQUENCE_SPAN_EVENT_FILTER, version, spanEventBaseTimeNanos);
    }

    /**
     * Reads the column value into the span.
     * The span has to be created with the version of the column value.
     */
    public void readSpanValue(Buffer buffer, SpanBo span, SpanDecodingContext decodingContext) {
        final byte version = buffer.readByte();
        if (version != span.getRawVersion()) {
            throw new IllegalStateException("version mismatch. span:" + span.getVersion()
                    + " columnValue:" + Byte.toUnsignedInt(version));
        }

        final SpanBitField bitField = new SpanBitField(buffer.readByte());

        final short serviceType = buffer.readShort();
        span.setServiceType(serviceType);

        switch (bitField.getApplicationServiceTypeEncodingStrategy()) {
            case PREV_EQUALS:
                span.setApplicationServiceType(serviceType);
                break;
            case RAW:
                span.setApplicationServiceType(buffer.readShort());
                break;
            default:
                throw new IllegalStateException("applicationServiceType");
        }

        if (!bitField.isRoot()) {
            span.setParentSpanId(buffer.readLong());
        } else {
            span.setParentSpanId(-1);
        }

        if (version == SpanVersion.TRACE_V3) {
            final long startTimeDelta = buffer.readSVLong();
            final long startTime = TimeUnit.MILLISECONDS.toNanos(span.getCollectorAcceptTime()) - startTimeDelta;
            final long elapsedNanos = buffer.readVLong();
            // elapsed millis of the TRACE_V3 layout: it is derived from elapsedNanos, so the stored value is skipped
            buffer.readVInt();
            span.setTraceTime(startTime, elapsedNanos, TimeUnit.NANOSECONDS);
        } else {
            final long startTimeDelta = buffer.readVLong();
            final long startTime = span.getCollectorAcceptTime() - startTimeDelta;
            final int elapsed = buffer.readVInt();
            span.setTraceTime(startTime, elapsed, TimeUnit.MILLISECONDS);
        }

        span.setRpc(buffer.readPrefixedString());

        span.setEndPoint(buffer.readPrefixedString());
        span.setRemoteAddr(buffer.readPrefixedString());
        span.setApiId(buffer.readSVInt());

        if (bitField.isSetErrorCode()) {
            span.setErrCode(buffer.readInt());
        }
        if (bitField.isSetHasException()) {
            int exceptionId = buffer.readSVInt();
            String exceptionMessage = buffer.readPrefixedString();
            ExceptionInfo exceptionInfo = new ExceptionInfo(exceptionId, exceptionMessage);
            span.setExceptionInfo(exceptionInfo);
        }

        if (bitField.isSetFlag()) {
            span.setFlag(buffer.readShort());
        }

        if (bitField.isSetLoggingTransactionInfo()) {
            span.setLoggingTransactionInfo(buffer.readByte());
        }

        span.setAcceptorHost(buffer.readPrefixedString());


        if (bitField.isSetAnnotation()) {
            annotationDecoder.readAnnotationList(span::addAnnotation, buffer, decodingContext);
        }

        if (bitField.isSetAttribute()) {
            List<AttributeBo> attributeBoList = attributeTranscoder.readAttributeList(buffer);
            span.setAttributeBoList(attributeBoList);
        }

        final long spanEventBaseTimeNanos = version == SpanVersion.TRACE_V3 ? span.getStartTimeNanos() : 0;
        readSpanEvent(span::addSpanEvent, buffer, decodingContext, SEQUENCE_SPAN_EVENT_FILTER, version, spanEventBaseTimeNanos);
    }

    private void readSpanEvent(SpanEventWriter writer, Buffer buffer, SpanDecodingContext decodingContext, SpanEventFilter spanEventFilter, byte version, long baseTimeNanos) {
        final int spanEventSize = buffer.readVInt();
        if (spanEventSize <= 0) {
            return;
        }
        SpanEventBo prev = null;
        for (int i = 0; i < spanEventSize; i++) {
            SpanEventBo spanEvent;
            final long startTime;
            final long endTime;
            if (version == SpanVersion.TRACE_V3) {
                startTime = baseTimeNanos + buffer.readSVLong();
                endTime = startTime + buffer.readVLong();
            } else {
                startTime = SpanEventBo.DEFAULT_START_TIME;
                endTime = SpanEventBo.DEFAULT_END_TIME;
            }
            if (i == 0) {
                spanEvent = readFirstSpanEvent(buffer, decodingContext);
            } else {
                spanEvent = readNextSpanEvent(buffer, prev, decodingContext);
            }
            if (version == SpanVersion.TRACE_V3) {
                spanEvent.setTraceTime(version, startTime, endTime, spanEvent.getStartElapsed());
            } else {
                spanEvent.setTraceTime(version, spanEvent.getStartElapsed(), spanEvent.getEndElapsed());
            }
            prev = spanEvent;
            boolean accept = spanEventFilter.filter(spanEvent);
            if (accept) {
                writer.write(spanEvent);
            }
        }
    }

    private SpanEventBo readNextSpanEvent(final Buffer buffer, final SpanEventBo prev, SpanDecodingContext decodingContext) {
        final SpanEventBo spanEventBo = new SpanEventBo();

        final SpanEventBitField bitField = new SpanEventBitField(buffer.readShort());

        switch (bitField.getStartElapsedEncodingStrategy()) {
            case PREV_DELTA:
                int startTimeDelta = buffer.readVInt();
                int startTime = startTimeDelta + prev.getStartElapsed();
                spanEventBo.setStartElapsed(startTime);
                break;
            case PREV_EQUALS:
                spanEventBo.setStartElapsed(prev.getStartElapsed());
                break;
            default:
                throw new IllegalStateException("unsupported SequenceEncodingStrategy");
        }
        spanEventBo.setEndElapsed(buffer.readVInt());

        switch (bitField.getSequenceEncodingStrategy()) {
            case PREV_DELTA:
                int sequenceDelta = buffer.readVInt();
                final int sequence = sequenceDelta + prev.getSequence();
                spanEventBo.setSequence((short) sequence);
                break;
            case PREV_ADD1:
                spanEventBo.setSequence((short) (prev.getSequence() + 1));
                break;
            default:
                throw new IllegalStateException("unsupported SequenceEncodingStrategy");
        }

        switch (bitField.getDepthEncodingStrategy()) {
            case RAW:
                spanEventBo.setDepth(buffer.readSVInt());
                break;
            case PREV_EQUALS:
                spanEventBo.setDepth(prev.getDepth());
                break;
            default:
                throw new IllegalStateException("unsupported DepthEncodingStrategy");
        }

        switch (bitField.getServiceTypeEncodingStrategy()) {
            case RAW:
                spanEventBo.setServiceType(buffer.readShort());
                break;
            case PREV_EQUALS:
                spanEventBo.setServiceType(prev.getServiceType());
                break;
            default:
                throw new IllegalStateException("unsupported ServiceTypeEncodingStrategy");
        }


        spanEventBo.setApiId(buffer.readSVInt());

        if (bitField.isSetEndPoint()) {
            spanEventBo.setEndPoint(buffer.readPrefixedString());
        }
        if (bitField.isSetDestinationId()) {
            spanEventBo.setDestinationId(buffer.readPrefixedString());
        }

        if (bitField.isSetNextSpanId()) {
            spanEventBo.setNextSpanId(buffer.readLong());
        }


        if (bitField.isSetHasException()) {
            int exceptionId = buffer.readSVInt();
            String exceptionMessage = buffer.readPrefixedString();
            ExceptionInfo exceptionInfo = new ExceptionInfo(exceptionId, exceptionMessage);
            spanEventBo.setExceptionInfo(exceptionInfo);
        }

        if (bitField.isSetAnnotation()) {
            annotationDecoder.readAnnotationList(spanEventBo::addAnnotation, buffer, decodingContext);
        }

        if (bitField.isSetNextAsyncId()) {
            spanEventBo.setNextAsyncId(buffer.readSVInt());
        }

        if (bitField.isSetAttribute()) {
            List<AttributeBo> attributeBoList = attributeTranscoder.readAttributeList(buffer);
            spanEventBo.setAttributeBoList(attributeBoList);
        }

        return spanEventBo;
    }

    private SpanEventBo readFirstSpanEvent(Buffer buffer, SpanDecodingContext decodingContext) {
        final SpanEventBitField bitField = new SpanEventBitField(buffer.readByte());

        final SpanEventBo firstSpanEvent = new SpanEventBo();
        firstSpanEvent.setStartElapsed(buffer.readVInt());
        firstSpanEvent.setEndElapsed(buffer.readVInt());

        firstSpanEvent.setSequence(buffer.readShort());
        firstSpanEvent.setDepth(buffer.readSVInt());
        firstSpanEvent.setServiceType(buffer.readShort());

        if (bitField.isSetEndPoint()) {
            firstSpanEvent.setEndPoint(buffer.readPrefixedString());
        }
        if (bitField.isSetDestinationId()) {
            firstSpanEvent.setDestinationId(buffer.readPrefixedString());
        }

        firstSpanEvent.setApiId(buffer.readSVInt());

        if (bitField.isSetNextSpanId()) {
            firstSpanEvent.setNextSpanId(buffer.readLong());
        }

        if (bitField.isSetHasException()) {
            int exceptionId = buffer.readSVInt();
            String exceptionMessage = buffer.readPrefixedString();
            ExceptionInfo exceptionInfo = new ExceptionInfo(exceptionId, exceptionMessage);
            firstSpanEvent.setExceptionInfo(exceptionInfo);
        }

        if (bitField.isSetAnnotation()) {
            annotationDecoder.readAnnotationList(firstSpanEvent::addAnnotation, buffer, decodingContext);
        }

        if (bitField.isSetNextAsyncId()) {
            firstSpanEvent.setNextAsyncId(buffer.readSVInt());
        }

        if (bitField.isSetAttribute()) {
            List<AttributeBo> attributeBoList = attributeTranscoder.readAttributeList(buffer);
            firstSpanEvent.setAttributeBoList(attributeBoList);
        }

        return firstSpanEvent;
    }

    public static class AnnotationDecoder {

        private static final AnnotationTranscoder transcoder = new AnnotationTranscoder();

        public void readAnnotationList(AnnotationWriter writer, Buffer buffer, SpanDecodingContext decodingContext) {
            int annotationListSize = buffer.readVInt();

            AnnotationBo prev = null;
            for (int i = 0; i < annotationListSize; i++) {
                AnnotationBo current;
                if (i == 0) {
                    current = readFirstAnnotationBo(buffer);
                } else {
                    current = readDeltaAnnotationBo(buffer, prev);
                }

                prev = current;
                writer.write(current);
            }
        }

        public AnnotationBo readFirstAnnotationBo(Buffer buffer) {
            final int key = buffer.readSVInt();
            byte valueType = buffer.readByte();
            byte[] valueBytes = buffer.readPrefixedBytes();
            return transcoder.decodeAnnotation(key, valueType, valueBytes);
        }

        public AnnotationBo readDeltaAnnotationBo(Buffer buffer, AnnotationBo prev) {
            final int prevKey = prev.getKey();
            int key = buffer.readSVInt() + prevKey;

            byte valueType = buffer.readByte();
            byte[] valueBytes = buffer.readPrefixedBytes();

            return transcoder.decodeAnnotation(key, valueType, valueBytes);
        }
    }

    private void readQualifier(BasicSpan basicSpan, Buffer buffer, SpanDecodingContext decodingContext, SpanHeader header) {
        final SpanOwner owner = basicSpan.getSpanOwner();

        if (header.hasServiceUid()) {
            // layout: [serviceUid(4)][appNameHash(1)][spanId(8)] then applicationInfo
            final ServiceUid serviceUid = ServiceUid.of(buffer.readInt());
            owner.setServiceName(decodingContext.getServiceName(serviceUid));
            owner.setServiceUid(new FixedServiceUid(serviceUid));

            buffer.readByte(); // applicationName hash: filter-only, the name below is authoritative
            basicSpan.setSpanId(buffer.readLong());
            readApplicationInfo(owner, buffer, decodingContext);
        } else {
            readApplicationInfo(owner, buffer, decodingContext);
            basicSpan.setSpanId(buffer.readLong());
        }

        if (!buffer.hasRemaining()) {
            // spanEventList.size() == 0
            return;
        }

        int firstSpanEventSequence = buffer.readSVInt();
        if (firstSpanEventSequence < 0) {
            // consume buffer
//            buffer.readByte();
//            readQualifierLocalAsyncIdBo(buffer);
            if (logger.isWarnEnabled()) {
                logger.warn("sequence overflow. firstSpanEventSequence:{} basicSpan:{}", firstSpanEventSequence, basicSpan);
            }
        }
        setLocalAsyncId(basicSpan, buffer);
    }

    private void readApplicationInfo(SpanOwner owner, Buffer buffer, SpanDecodingContext decodingContext) {
        owner.setApplicationName(decodingContext.encoding(buffer.readPrefixedBytes()));
        owner.setAgentId(decodingContext.encoding(buffer.readPrefixedBytes()));
        owner.setAgentStartTime(buffer.readVLong());
    }

    private void setLocalAsyncId(BasicSpan basicSpan, Buffer buffer) {
        final LocalAsyncIdBo localAsyncIdBo = readQualifierLocalAsyncIdBo(buffer);
        if (localAsyncIdBo != null) {
            if (basicSpan instanceof SpanChunkBo spanChunk) {
                spanChunk.setLocalAsyncId(localAsyncIdBo);
            } else {
                throw new IllegalStateException("decode error. unexpected span:" + basicSpan);
            }
        }
    }

    private LocalAsyncIdBo readQualifierLocalAsyncIdBo(Buffer buffer) {
        final byte bitField = buffer.readByte();
        if (SpanEventQualifierBitField.isSetAsync(bitField)) {
            final int asyncId = buffer.readInt();
            final int asyncSequence = buffer.readVInt();
            return new LocalAsyncIdBo(asyncId, asyncSequence);
        }
        return null;
    }

    @Override
    public void next(SpanDecodingContext decodingContext) {
        decodingContext.next();
    }

}
