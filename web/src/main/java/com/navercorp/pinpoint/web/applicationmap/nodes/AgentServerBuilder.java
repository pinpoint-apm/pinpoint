/*
 * Copyright 2017 NAVER Corp.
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

import com.navercorp.pinpoint.web.vo.agent.AgentAndStatus;
import com.navercorp.pinpoint.web.vo.agent.AgentInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds the server group list from the agent information.
 *
 * @author emeroad
 * @author minwoo.jung
 * @author HyunGil Jeong
 */
public class AgentServerBuilder {

    private final Logger logger = LogManager.getLogger(this.getClass());

    private final Set<AgentAndStatus> agentSet = new HashSet<>();

    public void addAgentInfo(AgentAndStatus agentInfo) {
        if (agentInfo == null) {
            return;
        }
        this.agentSet.add(agentInfo);
    }

    public ServerGroupList build() {
        if (logger.isDebugEnabled()) {
            List<String> agents = agentSet.stream()
                    .map(AgentAndStatus::getAgentInfo)
                    .map(AgentInfo::getAgentId)
                    .toList();
            logger.debug("build agents: {}", agents);
        }
        final ServerGroupList.Builder builder = ServerGroupList.newBuilder();
        for (AgentAndStatus agentAndStatus : agentSet) {
            final ServerInstance serverInstance = new ServerInstance(agentAndStatus.getAgentInfo(), agentAndStatus.getStatus());
            builder.addServerInstance(serverInstance);
        }
        return builder.build();
    }
}
