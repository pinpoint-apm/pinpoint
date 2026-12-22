/*
 * Copyright 2023 NAVER Corp.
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
 *
 */

package com.navercorp.pinpoint.web.applicationmap.map;

import com.navercorp.pinpoint.applicationmap.map.AcceptApplication;
import com.google.common.util.concurrent.MoreExecutors;
import com.navercorp.pinpoint.applicationmap.rawdata.LinkDataDuplexMap;
import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.common.trace.ServiceTypeFactory;
import com.navercorp.pinpoint.common.trace.ServiceTypeProperty;
import com.navercorp.pinpoint.applicationmap.dao.HostApplicationMapDao;
import com.navercorp.pinpoint.applicationmap.link.LinkKey;
import com.navercorp.pinpoint.web.applicationmap.map.processor.LinkDataMapProcessor;
import com.navercorp.pinpoint.applicationmap.rawdata.LinkCallData;
import com.navercorp.pinpoint.applicationmap.rawdata.LinkData;
import com.navercorp.pinpoint.applicationmap.rawdata.LinkDataMap;
import com.navercorp.pinpoint.web.applicationmap.service.LinkDataMapService;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.web.applicationmap.ApplicationMap;
import com.navercorp.pinpoint.web.security.ServerMapDataFilter;
import com.navercorp.pinpoint.web.websocket.message.RequestMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @author emeroad
 * @author HyunGil Jeong
 */
public abstract class LinkSelectorTestBase {

    private static final Random RANDOM = new Random();

    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    private final ApplicationsMapCreatorFactory applicationsMapCreatorFactory = new ApplicationsMapCreatorFactory(executor);

    protected final ServiceType testRpcServiceType = ServiceTypeFactory.of(9000, "TEST_RPC_CLIENT", ServiceTypeProperty.RECORD_STATISTICS);

    protected final Range range = Range.between(0, 100);
    protected final TimeWindow timeWindow = new TimeWindow(range);

    protected LinkDataMapService linkDataMapService;
    protected HostApplicationMapDao hostApplicationMapDao;
    protected LinkSelectorFactory linkSelectorFactory;

    protected abstract LinkSelectorType getLinkSelectorType();

    @BeforeEach
    public void setUp() throws Exception {
        this.linkDataMapService = mock(LinkDataMapService.class);
        this.hostApplicationMapDao = mock(HostApplicationMapDao.class);
        this.linkSelectorFactory = new LinkSelectorFactory(linkDataMapService, applicationsMapCreatorFactory, hostApplicationMapDao, Optional.empty(), () -> LinkDataMapProcessor.NO_OP);
    }

    @AfterEach
    public void cleanUp() {
        MoreExecutors.shutdownAndAwaitTermination(executor, Duration.ofSeconds(3));
    }

    @Test
    public void testServerMapDataFilter_filterApplicationsPerDepth() {
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final Application APP_C = new Application("APP_C", ServiceType.TEST_STAND_ALONE);
        final Application APP_D = new Application("APP_D", ServiceType.TEST_STAND_ALONE);
        final Application APP_E = new Application("APP_E", ServiceType.TEST_STAND_ALONE);
        final short slotTime = ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime();

        LinkDataMap link_A = new LinkDataMap();
        link_A.addLinkData(APP_A, "agentA", APP_B, "agentB", 1000, slotTime, 1);
        link_A.addLinkData(APP_A, "agentA", APP_C, "agentC", 1000, slotTime, 1);
        LinkDataMap link_B = new LinkDataMap();
        link_B.addLinkData(APP_B, "agentB", APP_D, "agentD", 1000, slotTime, 1);
        LinkDataMap link_C = new LinkDataMap();
        link_C.addLinkData(APP_C, "agentC", APP_E, "agentE", 1000, slotTime, 1);

        when(linkDataMapService.selectOutLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(link_A);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(link_B);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(link_C);
        when(linkDataMapService.selectInLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        RecordingServerMapDataFilter filter = new RecordingServerMapDataFilter(Set.of(APP_C));
        LinkSelectorFactory factory = new LinkSelectorFactory(linkDataMapService, applicationsMapCreatorFactory, hostApplicationMapDao,
                Optional.of(filter), () -> LinkDataMapProcessor.NO_OP);
        LinkSelector linkSelector = factory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 3, 0);

        assertThat(filter.singleCallCount).isZero();
        List<List<Application>> listCalls = filter.getListCalls();
        assertThat(listCalls).hasSizeGreaterThanOrEqualTo(2);
        assertThat(listCalls.get(0)).containsExactly(APP_A);
        assertThat(listCalls.get(1)).containsExactlyInAnyOrder(APP_B, APP_C);
        assertThat(listCalls).noneMatch(applications -> applications.contains(APP_E));

        verify(linkDataMapService, never()).selectOutLinkDataMap(eq(APP_C), any(TimeWindow.class));
        assertThat(linkData.getOutLinkData(new LinkKey(APP_B, APP_D))).isNotNull();
        assertThat(linkData.getOutLinkData(new LinkKey(APP_C, APP_E))).isNull();
    }

    @Test
    public void testServerMapDataFilter_skipsApplicationsOfTheLastDepth() {
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final Application APP_C = new Application("APP_C", ServiceType.TEST_STAND_ALONE);
        final short slotTime = ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime();

        LinkDataMap link_A = new LinkDataMap();
        link_A.addLinkData(APP_A, "agentA", APP_B, "agentB", 1000, slotTime, 1);
        link_A.addLinkData(APP_A, "agentA", APP_C, "agentC", 1000, slotTime, 1);

        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(link_A);
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        RecordingServerMapDataFilter filter = new RecordingServerMapDataFilter(Set.of());
        LinkSelectorFactory factory = new LinkSelectorFactory(linkDataMapService, applicationsMapCreatorFactory, hostApplicationMapDao,
                Optional.of(filter), () -> LinkDataMapProcessor.NO_OP);
        LinkSelector linkSelector = factory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 1, 0);

        // APP_B and APP_C are never searched, so they are not checked
        assertThat(filter.getListCalls()).containsExactly(List.of(APP_A));
        assertThat(linkData.getOutLinkData(new LinkKey(APP_A, APP_B))).isNotNull();
        assertThat(linkData.getOutLinkData(new LinkKey(APP_A, APP_C))).isNotNull();
    }

    private static class RecordingServerMapDataFilter implements ServerMapDataFilter {
        private final Set<Application> rejected;
        private final List<List<Application>> listCalls = Collections.synchronizedList(new ArrayList<>());
        private volatile int singleCallCount;

        RecordingServerMapDataFilter(Set<Application> rejected) {
            this.rejected = rejected;
        }

        List<List<Application>> getListCalls() {
            return listCalls;
        }

        @Override
        public boolean filter(Application application) {
            singleCallCount++;
            return rejected.contains(application);
        }

        @Override
        public List<Application> filterApplications(List<Application> applications) {
            listCalls.add(List.copyOf(applications));
            List<Application> passed = new ArrayList<>();
            for (Application application : applications) {
                if (!rejected.contains(application)) {
                    passed.add(application);
                }
            }
            return passed;
        }

        @Override
        public boolean filterLink(Application fromApplication, Application toApplication) {
            return false;
        }

        @Override
        public LinkDataMap linkDataFiltering(LinkDataMap linkDataMap, Application fromApplication, Application toApplication) {
            final LinkDataMap found = new LinkDataMap(linkDataMap.getTimeWindow());
            final LinkData linkData = linkDataMap.getLinkData(new LinkKey(fromApplication, toApplication));
            if (linkData != null) {
                found.addLinkData(linkData);
            }
            return found;
        }

        @Override
        public LinkData findLinkData(LinkDataMap linkDataMap, Application fromApplication, Application toApplication) {
            return linkDataMap.getLinkData(new LinkKey(fromApplication, toApplication));
        }

        @Override
        public boolean filter(WebSocketSession webSocketSession, RequestMessage requestMessage) {
            return false;
        }

        @Override
        public CloseStatus getCloseStatus(RequestMessage requestMessage) {
            return CloseStatus.NORMAL;
        }

        @Override
        public ApplicationMap dataFiltering(ApplicationMap map) {
            return map;
        }
    }

    final LinkDataMap newEmptyLinkDataMap() {
        return new LinkDataMap();
    }

    @Test
    public void testEmpty() {
        Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        when(linkDataMapService.selectOutLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectInLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap select = linkSelector.select(List.of(APP_A), timeWindow, 1, 1);

        assertEquals(0, select.size());
        assertEquals(0, select.getTotalCount());
    }

    @Test
    public void testCaller() {
        // APP_A -> APP_B
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        int callCount_A_B = 10;
        LinkDataMap linkDataMap = new LinkDataMap();
        linkDataMap.addLinkData(
                APP_A, "agentA",
                APP_B, "agentB",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);

        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(linkDataMap);
        when(linkDataMapService.selectInLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 1, 1);

        assertEquals(1, linkData.size());
        assertEquals(callCount_A_B, linkData.getTotalCount());

        assertThat(linkData.getOutLinkDataList()).hasSize(1);
        assertEquals(callCount_A_B, linkData.getOutLinkDataMap().getTotalCount());

        assertThat(linkData.getInLinkDataList()).isEmpty();
    }

    @Test
    public void testCaller_multiple() {
        // APP_A -> TARGET_1, TARGET_2, ...
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        int numTargets = RANDOM.nextInt(100);
        int callCount_A_APP = 4;
        LinkDataMap linkDataMap = new LinkDataMap();
        for (int i = 0; i < numTargets; i++) {
            String targetAppName = "TARGET_" + (i + 1);
            String targetAppAgentId = "target" + (i + 1);
            Application targetApp = new Application(targetAppName, ServiceType.TEST_STAND_ALONE);
            linkDataMap.addLinkData(
                    APP_A, "agentA",
                    targetApp, targetAppAgentId,
                    1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_APP);
        }
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(linkDataMap);
        when(linkDataMapService.selectInLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 1, 1);

        assertEquals(linkData.size(), numTargets);
        assertEquals(linkData.getTotalCount(), numTargets * callCount_A_APP);

        assertThat(linkData.getOutLinkDataList()).hasSize(numTargets);
        assertEquals(linkData.getOutLinkDataMap().getTotalCount(), numTargets * callCount_A_APP);

        assertThat(linkData.getInLinkDataList()).isEmpty();
    }

    @Test
    public void testCaller_3tier() {
        // APP_A -> APP_B -> APP_C
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final Application APP_C = new Application("APP_C", ServiceType.TEST_STAND_ALONE);
        int callCount_A_B = 10;
        LinkDataMap link_A_B = new LinkDataMap();
        link_A_B.addLinkData(
                APP_A, "agentA",
                APP_B, "agentB",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(link_A_B);

        LinkDataMap link_B_C = new LinkDataMap();
        int callCount_B_C = 20;
        link_B_C.addLinkData(
                APP_B, "agentB",
                APP_C, "agentC",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_B_C);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(link_B_C);

        when(linkDataMapService.selectInLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        // depth 1
        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 1, 1);

        assertEquals(1, linkData.size());
        assertEquals(callCount_A_B, linkData.getTotalCount());

        assertThat(linkData.getOutLinkDataList()).hasSize(1);
        assertEquals(callCount_A_B, linkData.getOutLinkDataMap().getTotalCount());
        assertSource_Target_TotalCount("APP_A->APP_B", linkData, new LinkKey(APP_A, APP_B), callCount_A_B);

        assertThat(linkData.getInLinkDataList()).isEmpty();

        // depth 2
        LinkSelector linkSelector2 = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData_depth2 = linkSelector2.select(List.of(APP_A), timeWindow, 2, 2);
        assertEquals(2, linkData_depth2.size());
        assertEquals(callCount_A_B + callCount_B_C, linkData_depth2.getTotalCount());

        LinkKey linkKey_A_B = new LinkKey(APP_A, APP_B);
        assertSource_Target_TotalCount("APP_A->APP_B", linkData_depth2, linkKey_A_B, callCount_A_B);

        LinkKey linkKey_B_C = new LinkKey(APP_B, APP_C);
        assertSource_Target_TotalCount("APP_B->APP_C", linkData_depth2, linkKey_B_C, callCount_B_C);
    }

    @Test
    public void testCaller_rpc() {
        // APP_A -> APP_B via "www.test.com/test"
        // Given
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final String rpcUri = "www.test.com/test";
        final Application RPC_A_B = new Application(rpcUri, testRpcServiceType);
        final Set<AcceptApplication> acceptApplications = Set.of(new AcceptApplication(rpcUri, APP_B));
        int callCount_A_B = 10;
        LinkDataMap linkDataMap = new LinkDataMap();
        linkDataMap.addLinkData(
                APP_A, "agentA",
                RPC_A_B, rpcUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);

        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(linkDataMap);
        when(linkDataMapService.selectInLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(hostApplicationMapDao.findAcceptApplicationName(eq(APP_A), any(Range.class))).thenReturn(acceptApplications);

        // When
        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 1, 1);

        // Then
        assertEquals(1, linkData.size());
        assertEquals(callCount_A_B, linkData.getTotalCount());

        assertThat(linkData.getOutLinkDataList()).hasSize(1);
        assertEquals(callCount_A_B, linkData.getOutLinkDataMap().getTotalCount());

        assertThat(linkData.getInLinkDataList()).isEmpty();

        LinkData linkData_A_B = linkData.getOutLinkData(new LinkKey(APP_A, APP_B));
        assertEquals(callCount_A_B, linkData_A_B.getTotalCount());

        List<LinkCallData> callDatas = List.copyOf(linkData_A_B.getLinkCallDataMap().getLinkDataList());
        assertThat(callDatas).hasSize(1);
        LinkCallData callData = callDatas.get(0);
        assertEquals(rpcUri, callData.getTarget().getApplicationName());
        assertEquals(testRpcServiceType, callData.getTarget().getServiceType());
    }

    @Test
    public void testCallee() {
        // APP_A -> APP_B
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        int callCount_A_B = 10;
        LinkDataMap linkDataMap = new LinkDataMap();
        linkDataMap.addLinkData(
                APP_A, "agentA",
                APP_B, "agentB",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);

        when(linkDataMapService.selectOutLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectInLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(linkDataMap);
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_B), timeWindow, 1, 1);

        assertEquals(linkData.size(), 1);
        assertEquals(linkData.getTotalCount(), callCount_A_B);

        assertThat(linkData.getOutLinkDataList()).isEmpty();

        assertThat(linkData.getInLinkDataList()).hasSize(1);
        assertEquals(linkData.getInLinkDataMap().getTotalCount(), callCount_A_B);
    }

    @Test
    public void testCallee_3tier() {
        // APP_A -> APP_B -> APP_C
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final Application APP_C = new Application("APP_C", ServiceType.TEST_STAND_ALONE);
        when(linkDataMapService.selectInLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());

        int callCount_A_B = 30;
        LinkDataMap linkDataMap_A_B = new LinkDataMap();
        linkDataMap_A_B.addLinkData(
                APP_A, "agentA",
                APP_B, "agentB",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);
        when(linkDataMapService.selectInLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(linkDataMap_A_B);

        int callCount_B_C = 40;
        LinkDataMap linkDataMap_B_C = new LinkDataMap();
        linkDataMap_B_C.addLinkData(
                APP_B, "agentB",
                APP_C, "agentC",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_B_C);
        when(linkDataMapService.selectInLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(linkDataMap_B_C);

        when(linkDataMapService.selectOutLinkDataMap(any(Application.class), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(hostApplicationMapDao.findAcceptApplicationName(any(Application.class), any(Range.class))).thenReturn(Set.of());

        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_C), timeWindow, 1, 1);

        assertEquals(1, linkData.size());
        assertEquals(callCount_B_C, linkData.getTotalCount());

        assertThat(linkData.getOutLinkDataList()).isEmpty();

        assertThat(linkData.getInLinkDataList()).hasSize(1);
        assertEquals(callCount_B_C, linkData.getTotalCount());

        // depth 2
        LinkSelector linkSelector2 = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData_depth2 = linkSelector2.select(List.of(APP_C), timeWindow, 2, 2);
        assertEquals(2, linkData_depth2.size());

        LinkKey linkKey_A_B = new LinkKey(APP_A, APP_B);
        assertTarget_Source_TotalCount("APP_A->APP_B", linkData_depth2, linkKey_A_B, callCount_A_B);

        LinkKey linkKey_B_C = new LinkKey(APP_B, APP_C);
        assertTarget_Source_TotalCount("APP_B->APP_C", linkData_depth2, linkKey_B_C, callCount_B_C);
    }

    @Test
    public void testVirtual() {
        // APP_A ---> APP_B via "www.test.com/test"
        //        |-> APP_C via "www.test.com/test"
        // Given
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final Application APP_C = new Application("APP_C", ServiceType.TEST_STAND_ALONE);
        final String rpcUri = "www.test.com/test";
        final Application RPC_A = new Application(rpcUri, testRpcServiceType);
        final Set<AcceptApplication> acceptApplications = Set.of(new AcceptApplication(rpcUri, APP_B), new AcceptApplication(rpcUri, APP_C));

        int callCount_A_B = 10;
        int callCount_A_C = 20;
        LinkDataMap linkDataMap = new LinkDataMap();
        linkDataMap.addLinkData(
                APP_A, "agentA",
                RPC_A, rpcUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B + callCount_A_C);

        LinkDataMap rpc_A_B_calleeLinkDataMap = new LinkDataMap();
        rpc_A_B_calleeLinkDataMap.addLinkData(
                APP_A, "agentA",
                APP_B, "agentB",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);
        LinkDataMap rpc_A_C_calleeLinkDataMap = new LinkDataMap();
        rpc_A_C_calleeLinkDataMap.addLinkData(
                APP_A, "agentA",
                APP_C, "agentC",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_C);

        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(linkDataMap);
        when(linkDataMapService.selectInLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectInLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(rpc_A_B_calleeLinkDataMap);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectInLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(rpc_A_C_calleeLinkDataMap);
        when(hostApplicationMapDao.findAcceptApplicationName(eq(APP_A), any(Range.class))).thenReturn(acceptApplications);

        // When
        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 1, 1);

        // Then
        LinkData linkData_A_B = linkData.getOutLinkData(new LinkKey(APP_A, APP_B));
        LinkData linkData_A_C = linkData.getOutLinkData(new LinkKey(APP_A, APP_C));
        assertEquals(callCount_A_B, linkData_A_B.getTotalCount());
        assertEquals(callCount_A_C, linkData_A_C.getTotalCount());

        List<LinkCallData> callData_A_Bs = List.copyOf(linkData_A_B.getLinkCallDataMap().getLinkDataList());
        assertThat(callData_A_Bs).hasSize(1);
        LinkCallData callData_A_B = callData_A_Bs.get(0);
        assertEquals(rpcUri, callData_A_B.getTarget().getApplicationName());
        assertEquals(testRpcServiceType, callData_A_B.getTarget().getServiceType());

        List<LinkCallData> callData_A_Cs = List.copyOf(linkData_A_C.getLinkCallDataMap().getLinkDataList());
        assertThat(callData_A_Cs).hasSize(1);
        LinkCallData callData_A_C = callData_A_Cs.get(0);
        assertEquals(rpcUri, callData_A_C.getTarget().getApplicationName());
        assertEquals(testRpcServiceType, callData_A_C.getTarget().getServiceType());
    }

    @Test
    public void testVirtual_mixed() {
        // APP_A ---> APP_B via "api.test.com/test", "b.test.com/test"
        //        |-> APP_C via "api.test.com/test", "c.test.com/test"
        // Given
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final Application APP_C = new Application("APP_C", ServiceType.TEST_STAND_ALONE);
        final String proxyUri = "api.test.com/test";
        final String bUri = "b.test.com/test";
        final String cUri = "c.test.com/test";
        final Application RPC_PROXY = new Application(proxyUri, testRpcServiceType);
        final Application RPC_B = new Application(bUri, testRpcServiceType);
        final Application RPC_C = new Application(cUri, testRpcServiceType);
        final Set<AcceptApplication> acceptApplications = Set.of(
                new AcceptApplication(proxyUri, APP_B),
                new AcceptApplication(proxyUri, APP_C),
                new AcceptApplication(bUri, APP_B),
                new AcceptApplication(cUri, APP_C)
        );

        int callCount_proxy_B = 10;
        int callCount_proxy_C = 20;
        int callCount_B = 4;
        int callCount_C = 7;
        LinkDataMap linkDataMap = new LinkDataMap();
        linkDataMap.addLinkData(
                APP_A, "agentA",
                RPC_PROXY, proxyUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_proxy_B + callCount_proxy_C);
        linkDataMap.addLinkData(
                APP_A, "agentA",
                RPC_B, bUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_B);
        linkDataMap.addLinkData(
                APP_A, "agentA",
                RPC_C, cUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_C);

        LinkDataMap calleeLinkDataMap_B = new LinkDataMap();
        calleeLinkDataMap_B.addLinkData(
                APP_A, "agentA",
                APP_B, "agentB",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_proxy_B + callCount_B);
        LinkDataMap calleeLinkDataMap_C = new LinkDataMap();
        calleeLinkDataMap_C.addLinkData(
                APP_A, "agentA",
                APP_C, "agentC",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_proxy_C + callCount_C);

        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(linkDataMap);
        when(linkDataMapService.selectInLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectInLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(calleeLinkDataMap_B);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectInLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(calleeLinkDataMap_C);
        when(hostApplicationMapDao.findAcceptApplicationName(eq(APP_A), any(Range.class))).thenReturn(acceptApplications);

        // When
        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 1, 1);

        // Then
        assertSource_Target_TotalCount("APP_A -> APP_B", linkData, new LinkKey(APP_A, APP_B), callCount_proxy_B + callCount_B);
        assertSource_Target_TotalCount("APP_A -> APP_C", linkData, new LinkKey(APP_A, APP_C), callCount_proxy_C + callCount_C);
        assertTarget_Source_TotalCount("APP_A -> APP_B", linkData, new LinkKey(APP_A, APP_B), callCount_proxy_B + callCount_B);
        assertTarget_Source_TotalCount("APP_A -> APP_C", linkData, new LinkKey(APP_A, APP_C), callCount_proxy_C + callCount_C);
    }

    /**
     * For situations where virtual nodes are visited, but their callee data are not fetched due to callee search limit.
     */
    @Test
    public void testVirtual_3tier_callee_limited() {
        // APP_A ---> APP_B via "gw.test.com/api" ---> APP_D via "api.test.com/test
        //        |-> APP_C via "gw.test.com/api" -|
        // Given
        final Application APP_A = new Application("APP_A", ServiceType.TEST_STAND_ALONE);
        final Application APP_B = new Application("APP_B", ServiceType.TEST_STAND_ALONE);
        final Application APP_C = new Application("APP_C", ServiceType.TEST_STAND_ALONE);
        final Application APP_D = new Application("APP_D", ServiceType.TEST_STAND_ALONE);
        final String gwUri = "gw.test.com/api";
        final String apiUri = "api.test.com/test";
        final Application RPC_GW = new Application(gwUri, testRpcServiceType);
        final Application RPC_API = new Application(apiUri, testRpcServiceType);
        final Set<AcceptApplication> gwAcceptApplications = Set.of(new AcceptApplication(gwUri, APP_B), new AcceptApplication(gwUri, APP_C));
        final Set<AcceptApplication> apiAcceptApplications = Set.of(new AcceptApplication(apiUri, APP_D));

        final int callCount_A_B = 4, callCount_A_C = 6;
        final int callCount_B_D = 4, callCount_C_D = 6;
        LinkDataMap callerlinkDataMap_A = new LinkDataMap();
        callerlinkDataMap_A.addLinkData(
                APP_A, "agentA",
                RPC_GW, gwUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);
        LinkDataMap callerLinkDataMap_B = new LinkDataMap();
        callerLinkDataMap_B.addLinkData(
                APP_B, "agentB",
                RPC_API, apiUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_B_D);
        LinkDataMap callerLinkDataMap_C = new LinkDataMap();
        callerLinkDataMap_C.addLinkData(
                APP_C, "agentC",
                RPC_API, apiUri,
                1000, testRpcServiceType.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_C_D);

        LinkDataMap calleeLinkDataMap_B = new LinkDataMap();
        calleeLinkDataMap_B.addLinkData(
                APP_A, "agentA",
                APP_B, "agentB",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_B);
        LinkDataMap calleeLinkDataMap_C = new LinkDataMap();
        calleeLinkDataMap_C.addLinkData(
                APP_A, "agentA",
                APP_C, "agentC",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_A_C);
        LinkDataMap calleeLinkDataMap_D = new LinkDataMap();
        calleeLinkDataMap_D.addLinkData(
                APP_B, "agentB",
                APP_D, "agentD",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_B_D);
        calleeLinkDataMap_D.addLinkData(
                APP_C, "agentC",
                APP_D, "agentD",
                1000, ServiceType.TEST_STAND_ALONE.getHistogramSchema().getNormalSlot().getSlotTime(), callCount_C_D);

        when(linkDataMapService.selectOutLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(callerlinkDataMap_A);
        when(linkDataMapService.selectInLinkDataMap(eq(APP_A), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(callerLinkDataMap_B);
        when(linkDataMapService.selectInLinkDataMap(eq(APP_B), any(TimeWindow.class))).thenReturn(calleeLinkDataMap_B);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(callerLinkDataMap_C);
        when(linkDataMapService.selectInLinkDataMap(eq(APP_C), any(TimeWindow.class))).thenReturn(calleeLinkDataMap_C);
        when(linkDataMapService.selectOutLinkDataMap(eq(APP_D), any(TimeWindow.class))).thenReturn(newEmptyLinkDataMap());
        when(linkDataMapService.selectInLinkDataMap(eq(APP_D), any(TimeWindow.class))).thenReturn(calleeLinkDataMap_D);
        when(hostApplicationMapDao.findAcceptApplicationName(eq(APP_A), any(Range.class))).thenReturn(gwAcceptApplications);
        when(hostApplicationMapDao.findAcceptApplicationName(eq(APP_B), any(Range.class))).thenReturn(apiAcceptApplications);
        when(hostApplicationMapDao.findAcceptApplicationName(eq(APP_C), any(Range.class))).thenReturn(apiAcceptApplications);

        // When
        LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(getLinkSelectorType());
        LinkDataDuplexMap linkData = linkSelector.select(List.of(APP_A), timeWindow, 2, 1);

        // Then
        LinkData linkData_A_B = linkData.getOutLinkData(new LinkKey(APP_A, APP_B));
        LinkData linkData_A_C = linkData.getOutLinkData(new LinkKey(APP_A, APP_C));
        assertEquals(callCount_A_B, linkData_A_B.getTotalCount());
        assertEquals(callCount_A_C, linkData_A_C.getTotalCount());
        LinkData linkData_B_D = linkData.getOutLinkData(new LinkKey(APP_B, APP_D));
        assertEquals(callCount_B_D, linkData_B_D.getTotalCount());
        LinkData linkData_C_D = linkData.getOutLinkData(new LinkKey(APP_C, APP_D));
        assertEquals(callCount_C_D, linkData_C_D.getTotalCount());

        LinkData inLinkData_A_B = linkData.getInLinkData(new LinkKey(APP_A, APP_B));
        LinkData inLinkData_A_C = linkData.getInLinkData(new LinkKey(APP_A, APP_C));
        assertEquals(callCount_A_B, inLinkData_A_B.getTotalCount());
        assertEquals(callCount_A_C, inLinkData_A_C.getTotalCount());
    }

    private void assertTarget_Source_TotalCount(String message, LinkDataDuplexMap linkData, LinkKey linkKey, long count) {
        LinkData inLinkData = linkData.getInLinkData(linkKey);
        long totalCount = inLinkData.getTotalCount();
        assertEquals(totalCount, count, message);
    }

    private void assertSource_Target_TotalCount(String message, LinkDataDuplexMap linkData, LinkKey linkKey, long count) {
        LinkData outLinkData = linkData.getOutLinkData(linkKey);
        long totalCount = outLinkData.getTotalCount();
        assertEquals(totalCount, count, message);
    }
}
