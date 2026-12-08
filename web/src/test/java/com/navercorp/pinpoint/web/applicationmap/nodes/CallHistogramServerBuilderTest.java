/*
 * Copyright 2026 NAVER Corp.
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

package com.navercorp.pinpoint.web.applicationmap.nodes;

import com.navercorp.pinpoint.applicationmap.histogram.TimeHistogram;
import com.navercorp.pinpoint.applicationmap.rawdata.AgentHistogramList;
import com.navercorp.pinpoint.common.trace.ServiceType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CallHistogramServerBuilderTest {

    private static final ServiceType SERVICE_TYPE = ServiceType.TEST_STAND_ALONE;

    @Test
    void build() {
        AgentHistogramList.Builder histogramBuilder = AgentHistogramList.newBuilder();
        histogramBuilder.addAgentHistogram("127.0.0.1:3306", SERVICE_TYPE, List.<TimeHistogram>of());
        histogramBuilder.addAgentHistogram("db-host:3306", SERVICE_TYPE, List.<TimeHistogram>of());

        CallHistogramServerBuilder builder = new CallHistogramServerBuilder();
        builder.addCallHistogramList(histogramBuilder.build());
        ServerGroupList serverGroupList = builder.build();

        assertThat(serverGroupList.getInstanceCount()).isEqualTo(2);
        assertThat(serverGroupList.getServerGroupList())
                .extracting(ServerGroup::getHostName)
                .containsExactlyInAnyOrder("127.0.0.1", "db-host");

        ServerInstance ipInstance = findInstance(serverGroupList, "127.0.0.1");
        assertThat(ipInstance.getName()).isEqualTo("127.0.0.1:3306");
        assertThat(ipInstance.getIp()).isEqualTo("127.0.0.1");
        assertThat(ipInstance.getServiceType()).isEqualTo(SERVICE_TYPE);

        ServerInstance hostInstance = findInstance(serverGroupList, "db-host");
        assertThat(hostInstance.getName()).isEqualTo("db-host:3306");
        assertThat(hostInstance.getIp()).isNull();
    }

    @Test
    void build_mergeSameInstance() {
        AgentHistogramList.Builder histogramBuilder = AgentHistogramList.newBuilder();
        histogramBuilder.addAgentHistogram("db-host:3306", SERVICE_TYPE, List.<TimeHistogram>of());
        AgentHistogramList agentHistogramList = histogramBuilder.build();

        CallHistogramServerBuilder builder = new CallHistogramServerBuilder();
        builder.addCallHistogramList(agentHistogramList);
        builder.addCallHistogramList(agentHistogramList);

        assertThat(builder.build().getInstanceCount()).isEqualTo(1);
    }

    @Test
    void build_empty() {
        CallHistogramServerBuilder builder = new CallHistogramServerBuilder();
        builder.addCallHistogramList(null);

        assertThat(builder.build().getServerGroupList()).isEmpty();
    }

    private ServerInstance findInstance(ServerGroupList serverGroupList, String hostName) {
        for (ServerGroup serverGroup : serverGroupList.getServerGroupList()) {
            if (serverGroup.getHostName().equals(hostName)) {
                return serverGroup.getInstanceList().get(0);
            }
        }
        throw new AssertionError("hostName not found: " + hostName);
    }
}
