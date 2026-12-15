/*
 * Copyright 2018 NAVER Corp.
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

package com.navercorp.pinpoint.web.service;

import com.navercorp.pinpoint.common.server.cluster.ClusterKey;
import com.navercorp.pinpoint.web.vo.agent.AgentInfo;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * @author HyunGil Jeong
 * @author Taejin Koo
 */
@Service
public class AgentServiceImpl implements AgentService {

    private final AgentInfoService agentInfoService;

    public AgentServiceImpl(AgentInfoService agentInfoService) {
        this.agentInfoService = Objects.requireNonNull(agentInfoService, "agentInfoService");
    }

    @Override
    public ClusterKey getClusterKey(String serviceName, String applicationName, String agentId) {
        final long currentTime = System.currentTimeMillis();

        final AgentInfo agentInfo = agentInfoService.findAgentInfo(agentId, currentTime);
        if (!isOwner(agentInfo, serviceName, applicationName, agentId)) {
            return null;
        }
        return buildClusterKey(agentInfo);
    }

    @Override
    public ClusterKey getClusterKey(String serviceName, String applicationName, String agentId, long startTimeStamp) {
        final AgentInfo agentInfo = agentInfoService.getAgentInfo(agentId, startTimeStamp);
        if (!isOwner(agentInfo, serviceName, applicationName, agentId)) {
            return null;
        }
        if (agentInfo.getStartTimestamp() != startTimeStamp) {
            return null;
        }
        return buildClusterKey(agentInfo);
    }

    private static boolean isOwner(AgentInfo agentInfo, String serviceName, String applicationName, String agentId) {
        if (agentInfo == null) {
            return false;
        }
        if (!Strings.CS.equals(agentInfo.getServiceName(), serviceName)) {
            return false;
        }
        if (!Strings.CS.equals(agentInfo.getApplicationName(), applicationName)) {
            return false;
        }
        return Strings.CS.equals(agentInfo.getAgentId(), agentId);
    }

    private static ClusterKey buildClusterKey(AgentInfo info) {
        Objects.requireNonNull(info, "info");
        return new ClusterKey(info.getServiceName(), info.getApplicationName(), info.getAgentId(), info.getStartTimestamp());
    }

}
