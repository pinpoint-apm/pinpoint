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


import com.navercorp.pinpoint.common.PinpointConstants;
import com.navercorp.pinpoint.common.server.bo.AnnotationBo;
import com.navercorp.pinpoint.common.server.bo.AnnotationComparator;
import com.navercorp.pinpoint.common.server.bo.AnnotationFactory;
import com.navercorp.pinpoint.common.server.bo.AttributeBo;
import com.navercorp.pinpoint.common.server.bo.ExceptionInfo;
import com.navercorp.pinpoint.common.server.bo.LocalAsyncIdBo;
import com.navercorp.pinpoint.common.server.bo.ParentApplication;
import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.bo.SpanChunkBo;
import com.navercorp.pinpoint.common.server.bo.SpanEventBo;
import com.navercorp.pinpoint.common.server.bo.SpanEventComparator;
import com.navercorp.pinpoint.common.server.bo.SpanOwner;
import com.navercorp.pinpoint.common.server.bo.TraceSourceType;
import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.common.trace.attribute.AttributeKeyValue;
import com.navercorp.pinpoint.common.trace.attribute.AttributeValue;
import com.navercorp.pinpoint.common.util.IdValidateUtils;
import com.navercorp.pinpoint.common.util.StringUtils;
import com.navercorp.pinpoint.grpc.MessageFormatUtils;
import com.navercorp.pinpoint.grpc.trace.PAcceptEvent;
import com.navercorp.pinpoint.grpc.trace.PAnnotation;
import com.navercorp.pinpoint.grpc.trace.PAttribute;
import com.navercorp.pinpoint.grpc.trace.PAttributeArrayValue;
import com.navercorp.pinpoint.grpc.trace.PAttributeKeyValueList;
import com.navercorp.pinpoint.grpc.trace.PAttributeValue;
import com.navercorp.pinpoint.grpc.trace.PIntStringValue;
import com.navercorp.pinpoint.grpc.trace.PLocalAsyncId;
import com.navercorp.pinpoint.grpc.trace.PMessageEvent;
import com.navercorp.pinpoint.grpc.trace.PNextEvent;
import com.navercorp.pinpoint.grpc.trace.PParentInfo;
import com.navercorp.pinpoint.grpc.trace.PSpan;
import com.navercorp.pinpoint.grpc.trace.PSpanChunk;
import com.navercorp.pinpoint.grpc.trace.PSpanEvent;
import com.navercorp.pinpoint.grpc.trace.PTransactionId;
import com.navercorp.pinpoint.io.SpanVersion;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;


/**
 * @author Woonduk Kang(emeroad)
 */
public class GrpcSpanBinder {

    private final Logger logger = LogManager.getLogger(this.getClass());

    private static final AnnotationFactory<PAnnotation> annotationFactory = new AnnotationFactory<>(new GrpcAnnotationHandler());

    private final TraceSourceType traceSourceType;

    public GrpcSpanBinder() {
        this(TraceSourceType.PINPOINT);
    }


    public GrpcSpanBinder(TraceSourceType traceSourceType) {
        this.traceSourceType = Objects.requireNonNull(traceSourceType, "traceSourceType");
    }


    public SpanBo bindSpanBo(PSpan pSpan, ServerHeader serverHeader, long requestTime) {
        checkVersion(pSpan.getVersion());

        return newSpanBo(pSpan, serverHeader, requestTime);
    }

    private void checkVersion(int version) {
        if (version != SpanVersion.TRACE_V2) {
            throw new IllegalStateException("unsupported version:" + version);
        }
    }

    // Creates a SpanBo pre-populated with SpanOwner derived from the ServerHeader.
    public SpanBo newSpanBo(PSpan pSpan, ServerHeader serverHeader, long requestTime) {
        SpanOwner spanOwner = SpanOwner.from(serverHeader);
        SpanBo spanBo = new SpanBo(pSpan.getVersion(), traceSourceType, spanOwner);
        return bind(spanBo, pSpan, requestTime);
    }

    /**
     * Binds the pSpan to the spanBo.
     * The spanBo has to be created with the version of the pSpan: the trace time is set in the time unit of its version.
     */
    public SpanBo bind(SpanBo spanBo, PSpan pSpan, long requestTime) {
        if (spanBo.getVersion() != pSpan.getVersion()) {
            throw new IllegalArgumentException("version mismatch. spanBo:" + spanBo.getVersion() + " pSpan:" + pSpan.getVersion());
        }
        spanBo.setCollectorAcceptTime(requestTime);

        if (!pSpan.hasTransactionId()) {
            throw new IllegalStateException("hasTransactionId() is false " + MessageFormatUtils.debugLog(pSpan));
        }
        final ServerTraceId transactionId = newTransactionId(pSpan.getTransactionId(), spanBo.getAgentId());
        spanBo.setTransactionId(transactionId);

        spanBo.setSpanId(pSpan.getSpanId());
        spanBo.setParentSpanId(pSpan.getParentSpanId());

        spanBo.setTraceTime(pSpan.getStartTime(), pSpan.getElapsed(), TimeUnit.MILLISECONDS);

        spanBo.setServiceType(pSpan.getServiceType());

        spanBo.setFlag((short) pSpan.getFlag());
        spanBo.setApiId(pSpan.getApiId());

        spanBo.setErrCode(pSpan.getErr());

        spanBo.setLoggingTransactionInfo((byte) pSpan.getLoggingTransactionInfo());

        spanBo.setApplicationServiceType(pSpan.getApplicationServiceType());

        if (pSpan.hasAcceptEvent()) {
            final PAcceptEvent acceptEvent = pSpan.getAcceptEvent();
            final String rpc = acceptEvent.getRpc();
            if (StringUtils.hasLength(rpc)) {
                spanBo.setRpc(rpc);
            }

            final String remoteAddr = acceptEvent.getRemoteAddr();
            if (StringUtils.hasLength(remoteAddr)) {
                spanBo.setRemoteAddr(remoteAddr);
            }

            final String endPoint = acceptEvent.getEndPoint();
            if (StringUtils.hasLength(endPoint)) {
                spanBo.setEndPoint(endPoint);
            }

            if (acceptEvent.hasParentInfo()) {
                final PParentInfo parentInfo = acceptEvent.getParentInfo();

                final String acceptorHost = parentInfo.getAcceptorHost();
                if (StringUtils.hasLength(acceptorHost)) {
                    spanBo.setAcceptorHost(acceptorHost);
                }

                final String parentApplicationName = parentInfo.getParentApplicationName();
                // If root node, parentApplicationName is null
                if (StringUtils.hasLength(parentApplicationName)) {
                    if (!IdValidateUtils.validateId(parentApplicationName, PinpointConstants.APPLICATION_NAME_MAX_LEN_V3)) {
                        SpanOwner owner = spanBo.getSpanOwner();
                        throw new IllegalArgumentException("Invalid parentApplicationName " + parentApplicationName
                                + " agent:" + owner.getServiceName() + "/" + owner.getApplicationName() + "/" + owner.getAgentId());
                    }
                    final String parentServiceName = parentInfo.getParentServiceName();
                    final int parentApplicationType = parentInfo.getParentApplicationType();
                    ParentApplication parentApplication = ParentApplication.of(parentServiceName, parentApplicationName, parentApplicationType);
                    spanBo.setParentApplication(parentApplication);
                }
            }
        }

        // FIXME span.errCode contains error of span and spanEvent
        // because exceptionInfo is the error information of span itself, exceptionInfo can be null even if errCode is not 0
        if (pSpan.hasExceptionInfo()) {
            final PIntStringValue pException = pSpan.getExceptionInfo();
            ExceptionInfo exceptionInfo = new ExceptionInfo(pException.getIntValue(), getExceptionMessage(pException));
            spanBo.setExceptionInfo(exceptionInfo);
        }

        List<AnnotationBo> annotationBoList = buildAnnotationList(pSpan.getAnnotationList());
        spanBo.setAnnotationBoList(annotationBoList);

        List<AttributeBo> attributeBoList = buildAttributeList(pSpan.getAttributeList());
        spanBo.setAttributeBoList(attributeBoList);

        return spanBo;
    }


    private String getExceptionMessage(PIntStringValue exceptionInfo) {
        if (exceptionInfo.hasStringValue()) {
            return exceptionInfo.getStringValue().getValue();
        }
        return null;
    }


    private void bind(SpanEventBo spanEvent, PSpanEvent pSpanEvent, SpanEventBo prevSpanEvent) {

        spanEvent.setSequence((short) pSpanEvent.getSequence());

        int startTime = getStartTimeDelta(pSpanEvent, prevSpanEvent);
        spanEvent.setTraceTime(SpanVersion.TRACE_V2, startTime, pSpanEvent.getEndElapsed());

        spanEvent.setServiceType((short) pSpanEvent.getServiceType());

        spanEvent.setApiId(pSpanEvent.getApiId());

        // v2 spec
        int depth = getDepthDelta(pSpanEvent, prevSpanEvent);
        spanEvent.setDepth(depth);

        if (pSpanEvent.hasNextEvent()) {
            final PNextEvent nextEvent = pSpanEvent.getNextEvent();
            final PNextEvent.FieldCase fieldCase = nextEvent.getFieldCase();
            if (fieldCase == PNextEvent.FieldCase.MESSAGEEVENT) {
                final PMessageEvent messageEvent = nextEvent.getMessageEvent();

                spanEvent.setNextSpanId(messageEvent.getNextSpanId());

                final String destinationId = messageEvent.getDestinationId();
                if (StringUtils.hasLength(destinationId)) {
                    spanEvent.setDestinationId(destinationId);
                }

                final String endPoint = messageEvent.getEndPoint();
                if (StringUtils.hasLength(endPoint)) {
                    spanEvent.setEndPoint(endPoint);
                }
            } else {
                logger.info("unknown nextEvent:{}", nextEvent);
            }
        }
        final int asyncEvent = pSpanEvent.getAsyncEvent();
        spanEvent.setNextAsyncId(asyncEvent);

        List<AnnotationBo> annotationList = buildAnnotationList(pSpanEvent.getAnnotationList());
        spanEvent.setAnnotationBoList(annotationList);

        List<AttributeBo> attributeList = buildAttributeList(pSpanEvent.getAttributeList());
        spanEvent.setAttributeBoList(attributeList);

        if (pSpanEvent.hasExceptionInfo()) {
            final PIntStringValue pException = pSpanEvent.getExceptionInfo();
            ExceptionInfo exceptionInfo = new ExceptionInfo(pSpanEvent.getExceptionInfo().getIntValue(), getExceptionMessage(pException));
            spanEvent.setExceptionInfo(exceptionInfo);
        }
    }

    private int getDepthDelta(PSpanEvent pSpanEvent, SpanEventBo prevSpanEvent) {
        final int depth = pSpanEvent.getDepth();
        if (depth == 0) {
            // depth compact case
            if (prevSpanEvent == null) {
                // first spanEvent
                return 0;
            } else {
                return prevSpanEvent.getDepth();
            }
        } else {
            return depth;
        }
    }

    private int getStartTimeDelta(PSpanEvent pSpanEvent, SpanEventBo prevSpanEvent) {
        if (prevSpanEvent == null) {
            return pSpanEvent.getStartElapsed();
        } else {
            return pSpanEvent.getStartElapsed() + prevSpanEvent.getStartElapsed();
        }
    }

    public SpanChunkBo bindSpanChunkBo(PSpanChunk pSpanChunk, ServerHeader serverHeader, long requestTime) {
        checkVersion(pSpanChunk.getVersion());

        final SpanChunkBo spanChunkBo = newSpanChunkBo(pSpanChunk, serverHeader, requestTime);
        if (pSpanChunk.hasLocalAsyncId()) {
            final PLocalAsyncId pLocalAsyncId = pSpanChunk.getLocalAsyncId();
            LocalAsyncIdBo localAsyncIdBo = new LocalAsyncIdBo(pLocalAsyncId.getAsyncId(), pLocalAsyncId.getSequence());
            spanChunkBo.setLocalAsyncId(localAsyncIdBo);
        }

        return spanChunkBo;
    }


    // Creates a SpanChunkBo pre-populated with SpanOwner derived from the ServerHeader.
    public SpanChunkBo newSpanChunkBo(PSpanChunk pSpanChunk, ServerHeader serverHeader, long requestTime) {
        SpanOwner owner = SpanOwner.from(serverHeader);
        SpanChunkBo spanChunkBo = new SpanChunkBo(pSpanChunk.getVersion(), traceSourceType, owner);
        return bind(spanChunkBo, pSpanChunk, requestTime);
    }

    /**
     * Binds the pSpanChunk to the spanChunkBo.
     * The spanChunkBo has to be created with the version of the pSpanChunk: the key time is set in the time unit of its version.
     */
    public SpanChunkBo bind(SpanChunkBo spanChunkBo, PSpanChunk pSpanChunk, long requestTime) {
        if (spanChunkBo.getVersion() != pSpanChunk.getVersion()) {
            throw new IllegalArgumentException("version mismatch. spanChunkBo:" + spanChunkBo.getVersion() + " pSpanChunk:" + pSpanChunk.getVersion());
        }
        spanChunkBo.setCollectorAcceptTime(requestTime);

        spanChunkBo.setApplicationServiceType((short) pSpanChunk.getApplicationServiceType());

        if (pSpanChunk.hasTransactionId()) {
            PTransactionId pTransactionId = pSpanChunk.getTransactionId();
            ServerTraceId transactionId = newTransactionId(pTransactionId, spanChunkBo.getAgentId());
            spanChunkBo.setTransactionId(transactionId);
        } else {
            if (logger.isWarnEnabled()) {
                SpanOwner owner = spanChunkBo.getSpanOwner();
                logger.warn("PTransactionId is not set {}/{}/{}", owner.getServiceName(), owner.getApplicationName(), owner.getAgentId());
            }
            throw new IllegalStateException("PTransactionId is not set");
        }

        spanChunkBo.setTraceTime(pSpanChunk.getKeyTime(), TimeUnit.MILLISECONDS);

        spanChunkBo.setSpanId(pSpanChunk.getSpanId());
        spanChunkBo.setEndPoint(pSpanChunk.getEndPoint());
        return spanChunkBo;
    }

    private ServerTraceId newTransactionId(PTransactionId pTransactionId, String spanAgentId) {
        return ServerTraceId.ofTransactionId(pTransactionId.getAgentId(), pTransactionId.getAgentStartTime(), pTransactionId.getSequence(), spanAgentId);
    }


    public List<SpanEventBo> bindSpanEventBoList(List<PSpanEvent> spanEventList) {
        if (CollectionUtils.isEmpty(spanEventList)) {
            return Collections.emptyList();
        }
        List<SpanEventBo> spanEventBoList = new ArrayList<>(spanEventList.size());
        SpanEventBo prevSpanEvent = null;
        for (PSpanEvent pSpanEvent : spanEventList) {
            final SpanEventBo spanEventBo = buildSpanEventBo(pSpanEvent, prevSpanEvent);
            spanEventBoList.add(spanEventBo);
            prevSpanEvent = spanEventBo;
        }

        spanEventBoList.sort(SpanEventComparator.INSTANCE);
        return spanEventBoList;
    }

    private List<AnnotationBo> buildAnnotationList(List<PAnnotation> pAnnotationList) {
        if (CollectionUtils.isEmpty(pAnnotationList)) {
            return Collections.emptyList();
        }
        List<AnnotationBo> boList = new ArrayList<>(pAnnotationList.size());
        for (PAnnotation tAnnotation : pAnnotationList) {
            final AnnotationBo annotationBo = newAnnotationBo(tAnnotation);
            boList.add(annotationBo);
        }

        boList.sort(AnnotationComparator.INSTANCE);
        return boList;
    }

    // for test
    public SpanEventBo buildSpanEventBo(PSpanEvent pSpanEvent, SpanEventBo prevSpanEvent) {
        Objects.requireNonNull(pSpanEvent, "pSpanEvent");

        final SpanEventBo spanEvent = new SpanEventBo();
        bind(spanEvent, pSpanEvent, prevSpanEvent);
        return spanEvent;
    }

    private AnnotationBo newAnnotationBo(PAnnotation pAnnotation) {
        Objects.requireNonNull(pAnnotation, "pAnnotation");

        return annotationFactory.buildAnnotation(pAnnotation);
    }

    private List<AttributeBo> buildAttributeList(List<PAttribute> pAttributeList) {
        if (CollectionUtils.isEmpty(pAttributeList)) {
            return Collections.emptyList();
        }
        List<AttributeBo> boList = new ArrayList<>(pAttributeList.size());
        for (PAttribute pAttribute : pAttributeList) {
            final AttributeBo attributeBo = newAttributeBo(pAttribute);
            if (attributeBo != null) {
                boList.add(attributeBo);
            }
        }
        return boList;
    }

    private AttributeBo newAttributeBo(PAttribute pAttribute) {
        final String key = pAttribute.getKey();
        if (!StringUtils.hasLength(key)) {
            return null;
        }
        final AttributeValue value = convertAttributeValue(pAttribute.getValue());
        if (value == null) {
            return null;
        }
        return new AttributeBo(key, value);
    }

    private AttributeValue convertAttributeValue(PAttributeValue pValue) {
        if (pValue == null) {
            return null;
        }
        final PAttributeValue.FieldCase fieldCase = pValue.getFieldCase();
        return switch (fieldCase) {
            case STRINGVALUE -> AttributeValue.of(pValue.getStringValue());
            case BOOLVALUE -> AttributeValue.of(pValue.getBoolValue());
            case LONGVALUE -> AttributeValue.of(pValue.getLongValue());
            case DOUBLEVALUE -> AttributeValue.of(pValue.getDoubleValue());
            case BINARYVALUE -> AttributeValue.of(pValue.getBinaryValue().toByteArray());
            case ARRAYVALUE -> convertValueArray(pValue.getArrayValue());
            case KVLISTVALUE -> convertKeyValueList(pValue.getKvlistValue());
            default -> null;
        };
    }

    private AttributeValue convertValueArray(PAttributeArrayValue arrayValue) {
        List<PAttributeValue> valuesList = arrayValue.getValuesList();
        List<AttributeValue> result = new ArrayList<>(valuesList.size());
        for (PAttributeValue pValue : valuesList) {
            AttributeValue av = convertAttributeValue(pValue);
            if (av != null) {
                result.add(av);
            }
        }
        return AttributeValue.of(result);
    }

    private AttributeValue convertKeyValueList(PAttributeKeyValueList kvlistValue) {
        List<PAttribute> valuesList = kvlistValue.getValuesList();
        AttributeKeyValue[] kvArray = new AttributeKeyValue[valuesList.size()];
        for (int i = 0; i < valuesList.size(); i++) {
            PAttribute pAttr = valuesList.get(i);
            AttributeValue av = convertAttributeValue(pAttr.getValue());
            kvArray[i] = AttributeKeyValue.of(pAttr.getKey(), av != null ? av : AttributeValue.of(""));
        }
        return AttributeValue.ofAttributeKeyValueList(kvArray);
    }
}
