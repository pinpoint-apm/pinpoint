/*
 * Copyright 2021 NAVER Corp.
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

package com.navercorp.pinpoint.web.applicationmap.appender.server.datasource;

import com.navercorp.pinpoint.applicationmap.histogram.Histogram;
import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.web.applicationmap.histogram.NodeHistogram;
import com.navercorp.pinpoint.web.applicationmap.nodes.Node;
import com.navercorp.pinpoint.web.applicationmap.nodes.AgentServerBuilder;
import com.navercorp.pinpoint.web.applicationmap.nodes.ServerGroupList;
import com.navercorp.pinpoint.web.vo.agent.AgentAndStatus;
import com.navercorp.pinpoint.web.vo.agent.AgentInfo;
import org.apache.commons.collections4.MapUtils;

import java.util.Map;
import java.util.Objects;

/**
 * Builds the server group list from the agent histograms of the node, without reading the agent info.
 *
 * @author jaehong.kim
 */
public class SimpleServerGroupListDataSource implements ServerGroupListDataSource {

    @Override
    public ServerGroupList createServerGroupList(Node node, Range range) {
        Objects.requireNonNull(node, "node");
        if (range.getTo() < 0) {
            return ServerGroupList.empty();
        }

        final NodeHistogram nodeHistogram = node.getNodeHistogram();
        if (nodeHistogram == null) {
            return ServerGroupList.empty();
        }
        final Map<String, Histogram> agentHistogramMap = nodeHistogram.getAgentHistogramMap();
        if (MapUtils.isEmpty(agentHistogramMap)) {
            return ServerGroupList.empty();
        }

        final AgentServerBuilder builder = new AgentServerBuilder();
        for (String agentId : agentHistogramMap.keySet()) {
            AgentInfo agentInfo = new AgentInfo();
            agentInfo.setAgentId(agentId);
            agentInfo.setHostName(agentId);
            agentInfo.setIp("");
            agentInfo.setAgentName("");
            agentInfo.setServiceType(node.getServiceType());

            builder.addAgentInfo(new AgentAndStatus(agentInfo));
        }
        return builder.build();
    }
}
