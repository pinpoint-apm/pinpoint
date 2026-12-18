/*
 * Copyright 2023 NAVER Corp.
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
package com.navercorp.pinpoint.realtime.dto;

import com.navercorp.pinpoint.common.server.util.StringPrecondition;

import java.util.List;
import java.util.Objects;

/**
 * @author youngjin.kim2
 */
public class ATCSupply implements RealtimeSupply {

    private final String serviceName;
    private final String applicationName;
    private final String agentId;
    private final long startTimestamp;
    private final String collectorId;
    private final List<Integer> values;
    private final Message message;

    public ATCSupply(String serviceName,
                     String applicationName,
                     String agentId,
                     long startTimestamp,
                     String collectorId,
                     List<Integer> values,
                     Message message) {
        this.serviceName = StringPrecondition.requireHasLength(serviceName, "serviceName");
        this.applicationName = StringPrecondition.requireHasLength(applicationName, "applicationName");
        this.agentId = StringPrecondition.requireHasLength(agentId, "agentId");
        this.startTimestamp = startTimestamp;
        this.collectorId = Objects.requireNonNull(collectorId, "collectorId");
        this.values = Objects.requireNonNull(values, "values");
        this.message = Objects.requireNonNull(message, "message");
    }

    public String getServiceName() {
        return serviceName;
    }

    @SuppressWarnings("unused")
    public String getApplicationName() {
        return applicationName;
    }

    public String getAgentId() {
        return agentId;
    }

    public long getStartTimestamp() {
        return startTimestamp;
    }

    @SuppressWarnings("unused")
    public String getCollectorId() {
        return collectorId;
    }

    public List<Integer> getValues() {
        return values;
    }

    public Message getMessage() {
        return message;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        ATCSupply atcSupply = (ATCSupply) o;
        return startTimestamp == atcSupply.startTimestamp && serviceName.equals(atcSupply.serviceName) && applicationName.equals(atcSupply.applicationName) && agentId.equals(atcSupply.agentId) && collectorId.equals(atcSupply.collectorId) && values.equals(atcSupply.values) && message == atcSupply.message;
    }

    @Override
    public int hashCode() {
        int result = serviceName.hashCode();
        result = 31 * result + applicationName.hashCode();
        result = 31 * result + agentId.hashCode();
        result = 31 * result + Long.hashCode(startTimestamp);
        result = 31 * result + collectorId.hashCode();
        result = 31 * result + values.hashCode();
        result = 31 * result + message.hashCode();
        return result;
    }

    @Override
    public String toString() {
        return "ATCSupply{" +
                "agentKey='" + serviceName + ':' + applicationName + ':' + agentId + ':' + startTimestamp +
                ", collectorId='" + collectorId + '\'' +
                ", values=" + values +
                ", message='" + message + '\'' +
                '}';
    }

    public enum Message {
        OK("OK"),
        CONNECTED("CONNECTED"),
        NO_RESPONSE("NO RESPONSE"),
        WEB_ERROR("WEB ERROR");

        private final String message;

        Message(String message) {
            this.message = message;
        }

        public String getMessage() {
            return message;
        }
    }

}
