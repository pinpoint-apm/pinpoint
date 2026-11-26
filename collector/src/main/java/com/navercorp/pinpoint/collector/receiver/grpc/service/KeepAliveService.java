/*
 * Copyright 2019 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.collector.receiver.grpc.service;

import com.navercorp.pinpoint.collector.grpc.lifecycle.PingSession;
import com.navercorp.pinpoint.collector.grpc.lifecycle.PingSessionRegistry;
import com.navercorp.pinpoint.collector.service.ApplicationServiceTypeService;
import com.navercorp.pinpoint.collector.service.async.AgentEventAsyncTaskService;
import com.navercorp.pinpoint.collector.service.async.AgentLifeCycleAsyncTaskService;
import com.navercorp.pinpoint.collector.service.async.AgentProperty;
import com.navercorp.pinpoint.collector.service.async.DefaultAgentProperty;
import com.navercorp.pinpoint.common.profiler.logging.ThrottledLogger;
import com.navercorp.pinpoint.common.server.uid.ServiceUid;
import com.navercorp.pinpoint.common.server.util.AgentEventType;
import com.navercorp.pinpoint.common.server.util.AgentLifeCycleState;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.grpc.Header;
import com.navercorp.pinpoint.io.request.ServiceUidSuppliers;
import com.navercorp.pinpoint.io.request.UidFetcherService;
import com.navercorp.pinpoint.io.request.UidNotFoundException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.Objects;

/**
 * @author jaehong.kim
 */
public class KeepAliveService {
    private final Logger logger = LogManager.getLogger(this.getClass());
    private final ThrottledLogger tLogger = ThrottledLogger.getUncountedIntervalLogger(logger);
    private final AgentEventAsyncTaskService agentEventAsyncTask;
    private final AgentLifeCycleAsyncTaskService agentLifeCycleAsyncTask;
    private final PingSessionRegistry pingSessionRegistry;
    private final ApplicationServiceTypeService applicationServiceTypeService;
    private final UidFetcherService uidFetcherService;

    public KeepAliveService(AgentEventAsyncTaskService agentEventAsyncTask,
                            AgentLifeCycleAsyncTaskService agentLifeCycleAsyncTask,
                            PingSessionRegistry pingSessionRegistry,
                            ApplicationServiceTypeService applicationServiceTypeService,
                            UidFetcherService uidFetcherService) {
        this.agentEventAsyncTask = Objects.requireNonNull(agentEventAsyncTask, "agentEventAsyncTask");
        this.agentLifeCycleAsyncTask = Objects.requireNonNull(agentLifeCycleAsyncTask, "agentLifeCycleAsyncTask");
        this.pingSessionRegistry = Objects.requireNonNull(pingSessionRegistry, "pingSessionRegistry");
        this.applicationServiceTypeService = Objects.requireNonNull(applicationServiceTypeService, "applicationServiceTypeService");
        this.uidFetcherService = Objects.requireNonNull(uidFetcherService, "uidFetcherService");
    }

    public void updateState() {
        final List<PingSession> lifecycles = pingSessionRegistry.values();
        for (PingSession lifecycle : lifecycles) {
            updateRunning(lifecycle, AgentLifeCycleState.RUNNING, AgentEventType.AGENT_PING);
        }
    }

    private AgentProperty newChannelProperties(PingSession pingSession) {
        final Header header = pingSession.getHeader();
        final String applicationName = header.getApplicationName();
        final String agentId = header.getAgentId();
        final long agentStartTime = header.getAgentStartTime();
        int serviceType = resolveServiceType(pingSession);
        ServiceUid serviceUid = resolveServiceUid(pingSession);
        return new DefaultAgentProperty(serviceUid, applicationName, serviceType, agentId, agentStartTime, header.getProperties());
    }

    /**
     * Blocking only while unresolved (in practice a cache hit: eager init + warmup),
     * so the first connect lifecycle event is not lost to a pending lookup.
     */
    private ServiceUid resolveServiceUid(PingSession pingSession) {
        final ServiceUid serviceUid = pingSession.getServiceUid();
        if (serviceUid != null) {
            return serviceUid;
        }

        final ServiceUid resolved = ServiceUidSuppliers
                .newSupplier(pingSession.getHeader().getServiceName(), uidFetcherService.newUidFetcher())
                .get();
        pingSession.updateServiceUid(resolved);
        return resolved;
    }

    private int resolveServiceType(PingSession pingSession) {
        int serviceType = pingSession.getServiceType();
        if (serviceType != ServiceType.UNDEFINED.getCode()) {
            return serviceType;
        }
        final Header header = pingSession.getHeader();
        if (!ServiceUid.DEFAULT_SERVICE_UID_NAME.equals(header.getServiceName())) {
            return serviceType;
        }
        int resolved = applicationServiceTypeService.getServiceTypeCode(header.getApplicationName());
        if (resolved != ServiceType.UNDEFINED.getCode()) {
            pingSession.setServiceType(resolved);
            return resolved;
        }
        // Final check: agentInfo may have updated transport context during lookup
        return pingSession.getServiceType();
    }

    public void updateState(PingSession lifecycle, ManagedAgentLifeCycle managedAgentLifeCycle) {
        final AgentLifeCycleState agentLifeCycleState = managedAgentLifeCycle.getMappedState();
        final AgentEventType agentEventType = managedAgentLifeCycle.getMappedEvent();
        if (managedAgentLifeCycle.isClosedEvent()) {
            updateState(lifecycle, System.currentTimeMillis(), lifecycle.nextEventIdAllocator(), true, agentLifeCycleState, agentEventType);
        } else {
            updateRunning(lifecycle, agentLifeCycleState, agentEventType);
        }
    }

    private void updateRunning(PingSession pingSession, AgentLifeCycleState agentLifeCycleState, AgentEventType agentEventType) {
        // reserved before the check: a later close event gets a newer timestamp and a higher id
        final long pingTimestamp = System.currentTimeMillis() - 1;
        final long eventId = pingSession.nextEventIdAllocator();
        // skip a closed session
        if (!pingSessionRegistry.contains(pingSession)) {
            return;
        }
        updateState(pingSession, pingTimestamp, eventId, false, agentLifeCycleState, agentEventType);
    }

    private void updateState(PingSession pingSession, long pingTimestamp, long eventId, boolean closeState, AgentLifeCycleState agentLifeCycleState, AgentEventType agentEventType) {
        final Header header = pingSession.getHeader();
        final long socketId = header.getSocketId();
        if (socketId == -1) {
            // TODO dump client ip for debug
            logger.warn("SocketId not exist. pingSession:{}", pingSession);
            // skip
            return;
        }

        try {
            final AgentProperty agentProperty = newChannelProperties(pingSession);
            long eventIdentifier = AgentLifeCycleAsyncTaskService.createEventIdentifier((int) socketId, (int) eventId);
            this.agentLifeCycleAsyncTask.handleLifeCycleEvent(agentProperty, pingTimestamp, agentLifeCycleState, eventIdentifier);
            this.agentEventAsyncTask.handleEvent(agentProperty, pingTimestamp, agentEventType);
        } catch (UidNotFoundException e) {
            tLogger.info("Service not found. Skipping state update. pingSession={}", pingSession);
        } catch (Exception e) {
            logger.warn("Failed to update state. closeState:{} lifeCycle={} {}/{}", closeState, pingSession, agentLifeCycleState, agentEventType, e);
        }
    }

    public void updateState(PingSession pingSession) {
        try {
            final long pingTimestamp = System.currentTimeMillis();
            final AgentProperty agentProperty = newChannelProperties(pingSession);
            this.agentLifeCycleAsyncTask.handlePingEvent(agentProperty, pingTimestamp);
        } catch (UidNotFoundException e) {
            tLogger.info("Service not found. Skipping ping event. pingSession={}", pingSession);
        } catch (Exception e) {
            logger.warn("Failed to update state. pingSession={}", pingSession, e);
        }
    }

}