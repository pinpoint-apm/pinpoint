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

package com.navercorp.pinpoint.common.server.bo;

import com.navercorp.pinpoint.common.server.trace.ServerTraceId;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.server.util.ByteUtils;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.io.SpanVersion;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * @author emeroad
 */
public class SpanBo implements BasicSpan {

    private static final int UNDEFINED = ServiceType.UNDEFINED.getCode();

    // version 0 means that the type of prefix's size is int.
    // It is fixed when the span is created: it decides the time unit of startTime and elapsed
    private final byte version;

    @NonNull
    private final TraceSourceType traceSourceType;

    private final SpanOwner owner;

    private ServerTraceId transactionId;

    private long spanId;
    private long parentSpanId;

    private ParentApplication parentApplication;

    // startTime and elapsed are in the time unit of the version: millis for pre-V3, nanos for TRACE_V3.
    // The end time is not kept: it is startTime + elapsed
    private long startTime;
    private long elapsed;

    private String rpc;
    private int serviceType;
    private String endPoint;
    private int apiId;

    private List<AnnotationBo> annotationBoList = new ArrayList<>();
    private short flag; // optional
    private int errCode;

    private final List<SpanEventBo> spanEventBoList = new ArrayList<>();
    private List<SpanChunkBo> spanChunkBoList;

    private long collectorAcceptTime;

    private ExceptionInfo exceptionInfo;

    private String exceptionClass;

    private int applicationServiceType;

    private String acceptorHost;
    private String remoteAddr; // optional

    private byte loggingTransactionInfo; //optional

    private List<AttributeBo> attributeBoList = new ArrayList<>();

    public SpanBo() {
        this(TraceSourceType.PINPOINT, new SpanOwner());
    }

    public SpanBo(TraceSourceType traceSourceType) {
        this(traceSourceType, new SpanOwner());
    }

    public SpanBo(TraceSourceType traceSourceType, SpanOwner owner) {
        this(SpanVersion.TRACE_V1, traceSourceType, owner);
    }

    /**
     * @param version the version as a number, 0 ~ 255
     */
    public SpanBo(int version, TraceSourceType traceSourceType, SpanOwner owner) {
        this(ByteUtils.toUnsignedByte(version), traceSourceType, owner);
    }

    /**
     * @param version the version as the unsigned byte that is stored. It is kept as it is
     */
    public SpanBo(byte version, TraceSourceType traceSourceType, SpanOwner owner) {
        this.traceSourceType = Objects.requireNonNull(traceSourceType, "traceSourceType");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.version = version;
    }

    @Override
    public int getVersion() {
        return Byte.toUnsignedInt(version);
    }

    public byte getRawVersion() {
        return version;
    }

    @NonNull
    @Override
    public TraceSourceType getTraceSourceType() {
        return traceSourceType;
    }

    public boolean isOpenTelemetry() {
        return traceSourceType == TraceSourceType.OPENTELEMETRY;
    }

    @Override
    public ServerTraceId getTransactionId() {
        return this.transactionId;
    }

    public void setTransactionId(ServerTraceId transactionId) {
        this.transactionId = transactionId;
    }

    @Override
    public SpanOwner getSpanOwner() {
        return owner;
    }

    @NonNull
    @Override
    public String getAgentId() {
        return owner.getAgentId();
    }

    @Override
    public String getAgentName() {
        return owner.getAgentName();
    }


    @NonNull
    @Override
    public String getApplicationName() {
        return owner.getApplicationName();
    }

    @NonNull
    @Override
    public String getServiceName() {
        return owner.getServiceName();
    }

    @Override
    public ServiceUid getServiceUid() {
        return owner.getServiceUid();
    }

    //------------

    @Override
    public long getAgentStartTime() {
        return owner.getAgentStartTime();
    }

    private TimeUnit timeUnit() {
        return TraceTimeUnit.ofVersion(this.version);
    }

    public long getStartTimeMillis() {
        return timeUnit().toMillis(startTime);
    }

    public long getStartTimeNanos() {
        return timeUnit().toNanos(startTime);
    }

    /**
     * Sets the span time fields: the epoch time of the start and the elapsed time.
     * They are kept in the time unit of the version: millis for pre-V3, nanos for TRACE_V3.
     * A time of a finer unit than the version is truncated.
     *
     * @param unit the time unit of startTime and elapsed
     */
    public void setTraceTime(long startTime, long elapsed, TimeUnit unit) {
        Objects.requireNonNull(unit, "unit");
        if (version == SpanVersion.TRACE_V3 && elapsed < 0) {
            throw new IllegalArgumentException("TRACE_V3 span elapsed time must be greater than or equal to 0");
        }

        final TimeUnit timeUnit = timeUnit();
        this.startTime = timeUnit.convert(startTime, unit);
        this.elapsed = timeUnit.convert(elapsed, unit);
    }

    public long getEndTimeMillis() {
        return timeUnit().toMillis(startTime + elapsed);
    }

    public long getEndTimeNanos() {
        return timeUnit().toNanos(startTime + elapsed);
    }

    /**
     * Returns the span elapsed time in milliseconds.
     */
    public int getElapsed() {
        return (int) timeUnit().toMillis(elapsed);
    }

    public long getElapsedNanos() {
        return timeUnit().toNanos(elapsed);
    }

    public void setElapsed(int elapsedMillis) {
        this.elapsed = timeUnit().convert(elapsedMillis, TimeUnit.MILLISECONDS);
    }


    public String getRpc() {
        return rpc;
    }

    public void setRpc(String rpc) {
        this.rpc = rpc;
    }

    @Override
    public long getSpanId() {
        return spanId;
    }

    @Override
    public void setSpanId(long spanId) {
        this.spanId = spanId;
    }

    public long getParentSpanId() {
        return parentSpanId;
    }

    public void setParentSpanId(long parentSpanId) {
        this.parentSpanId = parentSpanId;
    }

    public short getFlag() {
        return flag;
    }

    public void setFlag(short flag) {
        this.flag = flag;
    }

    public String getEndPoint() {
        return endPoint;
    }

    public void setEndPoint(String endPoint) {
        this.endPoint = endPoint;
    }

    public int getApiId() {
        return apiId;
    }

    public void setApiId(int apiId) {
        this.apiId = apiId;
    }

    public List<AnnotationBo> getAnnotationBoList() {
        return annotationBoList;
    }

    public void addAnnotation(AnnotationBo annotationBo) {
        if (annotationBo == null) {
            return;
        }
        this.annotationBoList.add(annotationBo);
    }

    public void setAnnotationBoList(List<AnnotationBo> anoList) {
        if (anoList == null) {
            return;
        }
        this.annotationBoList = anoList;
    }

    public void addSpanEventBoList(List<SpanEventBo> spanEventBoList) {
        if (spanEventBoList == null) {
            return;
        }
        this.spanEventBoList.addAll(spanEventBoList);
    }


    public void addSpanEvent(SpanEventBo spanEventBo) {
        if (spanEventBo == null) {
            return;
        }
        spanEventBoList.add(spanEventBo);
    }

    public List<SpanEventBo> getSpanEventBoList() {
        return spanEventBoList;
    }

    public List<SpanChunkBo> getSpanChunkBoList() {
        if (spanChunkBoList == null) {
            spanChunkBoList = new ArrayList<>();
        }
        return spanChunkBoList;
    }

    public void addSpanChunkBo(SpanChunkBo asyncSpanBo) {
        if (spanChunkBoList == null) {
            this.spanChunkBoList = new ArrayList<>();
        }
        this.spanChunkBoList.add(asyncSpanBo);
    }

    public int getServiceType() {
        return serviceType;
    }

    public void setServiceType(int serviceType) {
        this.serviceType = serviceType;
    }

    public int getErrCode() {
        return errCode;
    }

    public void setErrCode(int errCode) {
        this.errCode = errCode;
    }

    public boolean hasError() {
        return errCode > 0;
    }

    public String getAcceptorHost() {
        return acceptorHost;
    }

    public void setAcceptorHost(String acceptorHost) {
        this.acceptorHost = acceptorHost;
    }

    public String getRemoteAddr() {
        return remoteAddr;
    }

    public void setRemoteAddr(String remoteAddr) {
        this.remoteAddr = remoteAddr;
    }

    @Override
    public long getCollectorAcceptTime() {
        return collectorAcceptTime;
    }

    @Override
    public void setCollectorAcceptTime(long collectorAcceptTime) {
        this.collectorAcceptTime = collectorAcceptTime;
    }

    public boolean isRoot() {
        return -1L == parentSpanId;
    }

    public ExceptionInfo getExceptionInfo() {
        return exceptionInfo;
    }

    public boolean hasException() {
        return exceptionInfo != null;
    }

    public void setExceptionInfo(ExceptionInfo exceptionInfo) {
        this.exceptionInfo = exceptionInfo;
    }

    public String getExceptionClass() {
        return exceptionClass;
    }

    public void setExceptionClass(String exceptionClass) {
        this.exceptionClass = exceptionClass;
    }

    @Override
    public void setApplicationServiceType(int applicationServiceType) {
        this.applicationServiceType = applicationServiceType;
    }

    @Override
    public boolean hasApplicationServiceType() {
        return applicationServiceType != 0 && applicationServiceType != UNDEFINED;
    }

    @Override
    public int getApplicationServiceType() {
        if (hasApplicationServiceType()) {
            return this.applicationServiceType;
        } else {
            return this.serviceType;
        }
    }


    public ParentApplication getParentApplication() {
        return parentApplication;
    }

    public void setParentApplication(ParentApplication parentApplication) {
        this.parentApplication = parentApplication;
    }

    /**
     * @return loggingInfo key
     * @see com.navercorp.pinpoint.common.trace.LoggingInfo
     */
    public byte getLoggingTransactionInfo() {
        return loggingTransactionInfo;
    }


    public void setLoggingTransactionInfo(byte loggingTransactionInfo) {
        this.loggingTransactionInfo = loggingTransactionInfo;
    }

    public List<AttributeBo> getAttributeBoList() {
        return attributeBoList;
    }

    public void setAttributeBoList(List<AttributeBo> attributeBoList) {
        if (attributeBoList == null) {
            return;
        }
        this.attributeBoList = attributeBoList;
    }

    public void addAttribute(AttributeBo attributeBo) {
        if (attributeBo == null) {
            return;
        }
        if (this.attributeBoList == null) {
            this.attributeBoList = new ArrayList<>();
        }
        this.attributeBoList.add(attributeBo);
    }

    @Override
    public String toString() {
        return "SpanBo{" +
                "version=" + version +
                ", traceSourceType=" + traceSourceType +
                ", owner=" + owner +
                ", transactionId=" + transactionId +
                ", spanId=" + spanId +
                ", parentSpanId=" + parentSpanId +
                ", parentApplication=" + parentApplication +
                ", startTime=" + startTime +
                ", elapsed=" + elapsed +
                ", rpc='" + rpc + '\'' +
                ", serviceType=" + serviceType +
                ", endPoint='" + endPoint + '\'' +
                ", apiId=" + apiId +
                ", annotationBoList=" + annotationBoList +
                ", flag=" + flag +
                ", errCode=" + errCode +
                ", spanEventBoList=" + spanEventBoList +
                ", spanChunkBoList=" + spanChunkBoList +
                ", collectorAcceptTime=" + collectorAcceptTime +
                ", exceptionInfo=" + exceptionInfo +
                ", exceptionClass='" + exceptionClass + '\'' +
                ", applicationServiceType=" + applicationServiceType +
                ", acceptorHost='" + acceptorHost + '\'' +
                ", remoteAddr='" + remoteAddr + '\'' +
                ", loggingTransactionInfo=" + loggingTransactionInfo +
                ", attributeBoList=" + attributeBoList +
                '}';
    }

}
