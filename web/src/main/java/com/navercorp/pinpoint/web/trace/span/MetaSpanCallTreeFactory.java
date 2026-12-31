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

package com.navercorp.pinpoint.web.trace.span;

import com.navercorp.pinpoint.common.server.bo.AnnotationBo;
import com.navercorp.pinpoint.common.server.bo.ApiMetaDataBo;
import com.navercorp.pinpoint.common.server.bo.MethodTypeEnum;
import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.bo.SpanOwner;
import com.navercorp.pinpoint.common.server.bo.TraceSourceType;
import com.navercorp.pinpoint.common.server.trace.PinpointServerTraceId;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.common.util.AnnotationKeyUtils;
import com.navercorp.pinpoint.common.util.LineNumber;
import com.navercorp.pinpoint.io.SpanVersion;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * @author jaehong.kim
 */
public class MetaSpanCallTreeFactory {
    private static final long DEFAULT_TIMEOUT_MILLISEC = 60 * 1000;

    private static final String UNKNOWN_AGENT_ID = "UNKNOWN";
    private static final String CORRUPTED_AGENT_ID = "CORRUPTED";
    private static final long AGENT_START_TIME = 0;

    private final long timeoutMillisec = DEFAULT_TIMEOUT_MILLISEC;

    public CallTree unknown(final long startTimeMillis) {
        SpanOwner spanOwner = new SpanOwner();
        spanOwner.setAgentId(UNKNOWN_AGENT_ID);
        spanOwner.setApplicationName("UNKNOWN");

        final SpanBo rootSpan = new SpanBo(SpanVersion.TRACE_V1, TraceSourceType.PINPOINT, spanOwner);
        rootSpan.setTransactionId(new PinpointServerTraceId(UNKNOWN_AGENT_ID, AGENT_START_TIME, 0));
        rootSpan.setTraceTime(startTimeMillis, 0, TimeUnit.MILLISECONDS);
        rootSpan.setServiceType(ServiceType.UNKNOWN.getCode());

        ApiMetaDataBo apiMetaData = new ApiMetaDataBo(UNKNOWN_AGENT_ID, AGENT_START_TIME, 0, LineNumber.NO_LINE_NUMBER,
                MethodTypeEnum.WEB_REQUEST, "Unknown");
        final AnnotationBo apiMetaDataAnnotation = AnnotationBo.of(AnnotationKey.API_METADATA.getCode(), apiMetaData);

        final AnnotationBo argumentAnnotation = AnnotationBo.of(AnnotationKeyUtils.getArgs(0).getCode(), "No Agent Data");

        List<AnnotationBo> annotations = new ArrayList<>();
        annotations.add(apiMetaDataAnnotation);
        annotations.add(argumentAnnotation);
        rootSpan.setAnnotationBoList(annotations);

        return new MetaSpanCallTree(new SpanAlign(rootSpan, true));
    }

    public SpanCallTree corrupted(final String title, final long parentSpanId, final long spanId, final long startTimeMillis) {
        SpanOwner spanOwner = new SpanOwner();
        spanOwner.setAgentId(CORRUPTED_AGENT_ID);
        spanOwner.setApplicationName("CORRUPTED");

        final SpanBo rootSpan = new SpanBo(SpanVersion.TRACE_V1, TraceSourceType.PINPOINT, spanOwner);
        rootSpan.setParentSpanId(parentSpanId);
        rootSpan.setSpanId(spanId);
        rootSpan.setTraceTime(startTimeMillis, 0, TimeUnit.MILLISECONDS);

        rootSpan.setTransactionId(new PinpointServerTraceId(CORRUPTED_AGENT_ID, AGENT_START_TIME, 0));
        rootSpan.setServiceType(ServiceType.UNKNOWN.getCode());

        ApiMetaDataBo apiMetaData = new ApiMetaDataBo(CORRUPTED_AGENT_ID, AGENT_START_TIME, 0, LineNumber.NO_LINE_NUMBER,
                MethodTypeEnum.CORRUPTED, "...");
        final AnnotationBo apiMetaDataAnnotation = AnnotationBo.of(AnnotationKey.API_METADATA.getCode(), apiMetaData);

        int key = AnnotationKeyUtils.getArgs(0).getCode();
        String errorMessage = getErrorMessage(title, startTimeMillis);
        final AnnotationBo argumentAnnotation = AnnotationBo.of(key, errorMessage);

        List<AnnotationBo> annotations = new ArrayList<>();
        annotations.add(apiMetaDataAnnotation);
        annotations.add(argumentAnnotation);
        rootSpan.setAnnotationBoList(annotations);
        return new MetaSpanCallTree(new SpanAlign(rootSpan, true));
    }

    private String getErrorMessage(String title, long startTimeMillis) {
        if (System.currentTimeMillis() - startTimeMillis < timeoutMillisec) {
            return "Corrupted(waiting for packet) ";
        } else {
            if (title != null) {
                return "Corrupted(lost packet - " + title + ")";
            } else {
                return "Corrupted(lost packet)";
            }
        }
    }
}
