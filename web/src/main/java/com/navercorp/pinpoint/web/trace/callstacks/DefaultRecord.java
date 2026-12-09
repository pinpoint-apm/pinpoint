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

package com.navercorp.pinpoint.web.trace.callstacks;

import com.navercorp.pinpoint.common.server.bo.MethodTypeEnum;
import com.navercorp.pinpoint.common.trace.ServiceType;

/**
 * @author jaehong.kim
 */
public class DefaultRecord extends BaseRecord {
    public DefaultRecord(int tab, int id, int parentId, boolean method, String title, String arguments,
                         long begin, long beginTimeNanos, long endTimeNanos,
                         long elapsedNanos, long gapNanos,
                         String agentId, String agentName, String applicationName, String serviceName,
                         ServiceType serviceType,
                         String destinationId, boolean hasChild, boolean hasException, String transactionId, long spanId,
                         long executionNanos, MethodTypeEnum methodTypeEnum, boolean isAuthorized, int lineNumber, String location) {
        this.tab = tab;
        this.id = id;
        this.parentId = parentId;
        this.method = method;

        this.title = title;
        this.arguments = arguments;
        this.begin = begin;
        this.beginTimeNanos = beginTimeNanos;
        this.endTimeNanos = endTimeNanos;
        this.elapsedNanos = elapsedNanos;
        this.gapNanos = gapNanos;
        this.agentId = agentId;
        this.agentName = agentName;

        this.applicationName = applicationName;
        this.serviceName = serviceName;
        this.apiServiceType = serviceType;
        this.destinationId = destinationId;

        this.excludeFromTimeline = serviceType == null || serviceType.isInternalMethod();
        this.hasChild = hasChild;
        this.hasException = hasException;

        this.transactionId = transactionId;
        this.spanId = spanId;

        this.executionNanos = executionNanos;
        this.methodTypeEnum = methodTypeEnum;
        this.isAuthorized = isAuthorized;

        this.lineNumber = lineNumber;
        this.location = location;
    }

    @Override
    public String toString() {
        return "{tab=" +
                tab +
                ", id=" +
                id +
                ", parentId=" +
                parentId +
                ", method=" +
                method +
                ", title=" +
                title +
                ", simpleClassName=" +
                simpleClassName +
                ", fullApiDescription=" +
                fullApiDescription +
                ", arguments=" +
                arguments +
                ", begin=" +
                begin +
                ", beginTimeNanos=" +
                beginTimeNanos +
                ", endTimeNanos=" +
                endTimeNanos +
                ", elapsedNanos=" +
                elapsedNanos +
                ", gapNanos=" +
                gapNanos +
                ", executionNanos=" +
                executionNanos +
                ", agentId=" +
                agentId +
                ", applicationName=" +
                applicationName +
                ", serviceName=" +
                serviceName +
                ", serviceType=" +
                apiServiceType +
                ", destinationId=" +
                destinationId +
                ", excludeFromTimeline=" +
                excludeFromTimeline +
                ", transactionId=" +
                transactionId +
                ", spanId=" +
                spanId +
                ", hasChild=" +
                hasChild +
                ", hasException=" +
                hasException +
                ", methodTypeEnum=" +
                methodTypeEnum +
                ", isAuthorized=" +
                isAuthorized +
                ", lineNumber=" +
                lineNumber +
                ", location=" +
                location +
                "}";
    }
}
