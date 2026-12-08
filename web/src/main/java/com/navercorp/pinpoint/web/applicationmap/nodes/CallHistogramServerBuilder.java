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

import com.navercorp.pinpoint.applicationmap.rawdata.AgentHistogram;
import com.navercorp.pinpoint.applicationmap.rawdata.AgentHistogramList;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.common.trace.ServiceType;
import inet.ipaddr.IPAddressString;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Builds the server group list from the call histograms, for nodes that have no agent. e.g. terminal nodes
 *
 * @author emeroad
 * @author minwoo.jung
 * @author HyunGil Jeong
 */
public class CallHistogramServerBuilder {

    // only the name and the service type of the instance are used, the histogram is not
    private final Set<Application> instances = new LinkedHashSet<>();

    public void addCallHistogramList(AgentHistogramList agentHistogramList) {
        if (agentHistogramList == null) {
            return;
        }
        for (AgentHistogram agentHistogram : agentHistogramList.getAgentHistogramList()) {
            this.instances.add(agentHistogram.getAgentId());
        }
    }

    public ServerGroupList build() {
        final ServerGroupList.Builder builder = ServerGroupList.newBuilder();
        for (Application instance : instances) {
            final String instanceName = instance.getApplicationName();
            final String hostName = getHostName(instanceName);
            final String ip = getIp(hostName);
            final ServiceType serviceType = instance.getServiceType();

            final ServerInstance serverInstance = new ServerInstance(hostName, instanceName, serviceType, ip);
            builder.addServerInstance(serverInstance);
        }
        return builder.build();
    }

    private String getHostName(String instanceName) {
        final int pos = instanceName.indexOf(':');
        if (pos > 0) {
            return instanceName.substring(0, pos);
        } else {
            return instanceName;
        }
    }

    private String getIp(String host) {
        IPAddressString ipAddressString = new IPAddressString(host);
        if (ipAddressString.isIPAddress()) {
            return host;
        }
        return null;
    }
}
