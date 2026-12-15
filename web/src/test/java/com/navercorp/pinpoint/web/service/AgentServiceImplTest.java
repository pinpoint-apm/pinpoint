/*
 * Copyright 2014 NAVER Corp.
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

package com.navercorp.pinpoint.web.service;

import com.navercorp.pinpoint.common.server.cluster.ClusterKey;
import com.navercorp.pinpoint.web.vo.agent.AgentInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentServiceImplTest {

    private static final String SERVICE = "service-a";
    private static final String APPLICATION = "app";
    private static final String AGENT_ID = "agent";
    private static final long START_TIME = 1000L;

    @Mock
    AgentInfoService agentInfoService;

    AgentService agentService;

    @BeforeEach
    void setUp() {
        this.agentService = new AgentServiceImpl(agentInfoService);
    }

    private static AgentInfo newAgentInfo() {
        AgentInfo agentInfo = new AgentInfo();
        agentInfo.setServiceName(SERVICE);
        agentInfo.setApplicationName(APPLICATION);
        agentInfo.setAgentId(AGENT_ID);
        agentInfo.setStartTimestamp(START_TIME);
        return agentInfo;
    }

    @Test
    void getClusterKey() {
        when(agentInfoService.findAgentInfo(eq(AGENT_ID), anyLong())).thenReturn(newAgentInfo());

        ClusterKey clusterKey = agentService.getClusterKey(SERVICE, APPLICATION, AGENT_ID);

        assertNotNull(clusterKey);
        assertEquals(SERVICE, clusterKey.getServiceName());
        assertEquals(APPLICATION, clusterKey.getApplicationName());
        assertEquals(AGENT_ID, clusterKey.getAgentId());
        assertEquals(START_TIME, clusterKey.getStartTimestamp());
    }

    @Test
    void getClusterKey_notFound() {
        assertNull(agentService.getClusterKey(SERVICE, APPLICATION, AGENT_ID));
        assertNull(agentService.getClusterKey(SERVICE, APPLICATION, AGENT_ID, START_TIME));
    }

    @Test
    void getClusterKey_otherService() {
        when(agentInfoService.findAgentInfo(eq(AGENT_ID), anyLong())).thenReturn(newAgentInfo());
        when(agentInfoService.getAgentInfo(AGENT_ID, START_TIME)).thenReturn(newAgentInfo());

        assertNull(agentService.getClusterKey("service-b", APPLICATION, AGENT_ID));
        assertNull(agentService.getClusterKey("service-b", APPLICATION, AGENT_ID, START_TIME));
    }

    @Test
    void getClusterKey_otherApplication() {
        when(agentInfoService.findAgentInfo(eq(AGENT_ID), anyLong())).thenReturn(newAgentInfo());
        when(agentInfoService.getAgentInfo(AGENT_ID, START_TIME)).thenReturn(newAgentInfo());

        assertNull(agentService.getClusterKey(SERVICE, "other-app", AGENT_ID));
        assertNull(agentService.getClusterKey(SERVICE, "other-app", AGENT_ID, START_TIME));
    }

    @Test
    void getClusterKey_startTime() {
        when(agentInfoService.getAgentInfo(AGENT_ID, START_TIME)).thenReturn(newAgentInfo());

        assertNotNull(agentService.getClusterKey(SERVICE, APPLICATION, AGENT_ID, START_TIME));
    }
}
