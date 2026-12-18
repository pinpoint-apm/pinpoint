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

/**
 * @author youngjin.kim2
 */
public class ATCDemand implements RealtimeDemand {

    private final long id;
    private final String serviceName;
    private final String applicationName;
    private final String agentId;
    private final long startTimestamp;

    public ATCDemand(long id,
                     String serviceName,
                     String applicationName,
                     String agentId,
                     long startTimestamp) {
        this.id = id;
        this.serviceName = StringPrecondition.requireHasLength(serviceName, "serviceName");
        this.applicationName = StringPrecondition.requireHasLength(applicationName, "applicationName");
        this.agentId = StringPrecondition.requireHasLength(agentId, "agentId");
        this.startTimestamp = startTimestamp;
    }

    public long getId() {
        return id;
    }

    public String getServiceName() {
        return serviceName;
    }

    public String getApplicationName() {
        return applicationName;
    }

    public String getAgentId() {
        return agentId;
    }

    public long getStartTimestamp() {
        return startTimestamp;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        ATCDemand atcDemand = (ATCDemand) o;
        return id == atcDemand.id && startTimestamp == atcDemand.startTimestamp && serviceName.equals(atcDemand.serviceName) && applicationName.equals(atcDemand.applicationName) && agentId.equals(atcDemand.agentId);
    }

    @Override
    public int hashCode() {
        int result = Long.hashCode(id);
        result = 31 * result + serviceName.hashCode();
        result = 31 * result + applicationName.hashCode();
        result = 31 * result + agentId.hashCode();
        result = 31 * result + Long.hashCode(startTimestamp);
        return result;
    }

    @Override
    public String toString() {
        return "ATCDemand{" +
                "id=" + id +
                ", clusterKey='" + serviceName + ':' + applicationName + ':' + agentId + ':' + startTimestamp +
                '}';
    }
}
