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
import org.jspecify.annotations.Nullable;

/**
 * @author Taejin Koo
 */
public interface AgentService {

    /**
     * @return null if the agent is not found, or does not belong to the given service and application
     */
    @Nullable
    ClusterKey getClusterKey(String serviceName, String applicationName, String agentId);

    /**
     * @return null if the agent is not found, or does not belong to the given service and application
     */
    @Nullable
    ClusterKey getClusterKey(String serviceName, String applicationName, String agentId, long startTimeStamp);

}
