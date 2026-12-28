/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.web.heatmap.service;

import com.navercorp.pinpoint.applicationmap.link.LinkKey;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.common.server.uid.Service;
import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindowSlotCentricSampler;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.common.trace.ServiceTypeFactory;
import com.navercorp.pinpoint.common.trace.ServiceTypeProperty;
import com.navercorp.pinpoint.web.heatmap.dao.HeatmapChartDao;
import com.navercorp.pinpoint.web.heatmap.vo.ElapsedTimeBucketInfo;
import com.navercorp.pinpoint.web.heatmap.vo.HeatMapData;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapAgentSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapInLinkSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapResultCell;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapResolvedLinks;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapOutLink;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkTypeRangeSearchKey;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * @author minwoo-jung
 */
@ExtendWith(MockitoExtension.class)
class HeatmapChartServiceImplTest {

    private final Logger logger = LogManager.getLogger(this.getClass());

    @Mock
    private HeatmapChartDao heatmapChartDao;

    @Mock
    private LinkHeatmapLinkResolver linkResolver;

    private HeatmapChartServiceImpl heatmapChartService;

    private static final String LINK_TABLE_NAME = "heatmapStatLink";
    private static final String IN_LINK_TABLE_NAME = "heatmapStatInLink";

    private static final String APPLICATION_TABLE_NAME = "heatmapStatApp";
    private static final String TABLE_NAME = "heatmapStat";
    private static final String SERVICE_NAME = "DEFAULT";
    private static final String APPLICATION_NAME = "testApp";
    private static final String AGENT_ID = "testAgent";

    @BeforeEach
    public void setUp() {
        heatmapChartService = newService();
        lenient().when(linkResolver.resolveLinks(any(), any())).thenReturn(outLinks());
    }

    private HeatmapResolvedLinks outLinks(HeatmapOutLink... outLinks) {
        return new HeatmapResolvedLinks(List.of(outLinks), List.of());
    }

    private HeatmapChartServiceImpl newService() {
        return new HeatmapChartServiceImpl(heatmapChartDao, linkResolver, APPLICATION_TABLE_NAME, TABLE_NAME,
                LINK_TABLE_NAME, IN_LINK_TABLE_NAME);
    }

    private TimeWindow newTimeWindow() {
        long from = 1788447600000L;
        long to = from + 600_000L;
        return new TimeWindow(Range.between(from, to), new TimeWindowSlotCentricSampler(10000L, 60));
    }

    @Test
    public void getHeatmapLinkData_outLinkIsQueriedWithItsDestinationsAndType() {
        TimeWindow timeWindow = newTimeWindow();
        long slot = timeWindow.refineTimestamp(1788447600000L);
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("db1", ServiceType.UNKNOWN_DB);
        int fromType = ServiceType.STAND_ALONE.getCode();
        int dbType = ServiceType.UNKNOWN_DB.getCode();
        List<LinkKey> unfilteredLinks = List.of(new LinkKey(from, to));
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(unfilteredLinks);
        when(linkResolver.resolveLinks(unfilteredLinks, timeWindow.getWindowRange()))
                .thenReturn(outLinks(new HeatmapOutLink(SERVICE_NAME, APPLICATION_NAME, fromType, List.of("db1"), dbType)));

        ArgumentCaptor<HeatmapLinkSearchKey> captor = ArgumentCaptor.forClass(HeatmapLinkSearchKey.class);
        when(heatmapChartDao.getHeatmapLinkData(captor.capture()))
                .thenReturn(List.of(
                        new HeatmapResultCell(slot, 200, 3, "suc"),
                        new HeatmapResultCell(slot, 200, 1, "fal")));

        HeatMapData heatMapData = heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        HeatmapLinkSearchKey key = captor.getValue();
        assertEquals(LINK_TABLE_NAME, key.getTableName());
        assertEquals(SERVICE_NAME, key.getServiceName());
        assertEquals(APPLICATION_NAME, key.getApplicationName());
        assertEquals(fromType, key.getApplicationServiceType());
        assertEquals(List.of("db1"), key.getDestinations());
        assertEquals(dbType, key.getDestinationServiceType());
        assertEquals(200, key.getElapsedTimeInterval());

        assertEquals(3, heatMapData.getHeatmapSummary().totalSuccessCount());
        assertEquals(1, heatMapData.getHeatmapSummary().totalFailCount());
    }

    @Test
    public void getHeatmapLinkData_rpcDestinationIsQueriedByRpcRange() {
        TimeWindow timeWindow = newTimeWindow();
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("appB", ServiceType.STAND_ALONE);
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(List.of(new LinkKey(from, to)));
        when(linkResolver.resolveLinks(any(), any()))
                .thenReturn(outLinks(new HeatmapOutLink(SERVICE_NAME, APPLICATION_NAME, ServiceType.STAND_ALONE.getCode(), List.of("b1:8080", "b2:8080"), null)));

        ArgumentCaptor<HeatmapLinkTypeRangeSearchKey> captor = ArgumentCaptor.forClass(HeatmapLinkTypeRangeSearchKey.class);
        when(heatmapChartDao.getHeatmapLinkDataByTypeRange(captor.capture())).thenReturn(List.of());

        heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        HeatmapLinkTypeRangeSearchKey key = captor.getValue();
        assertEquals(List.of("b1:8080", "b2:8080"), key.getDestinations());
        assertEquals(9000, key.getMinDestinationServiceType());
        assertEquals(9999, key.getMaxDestinationServiceType());
        verify(heatmapChartDao, never()).getHeatmapLinkData(any());
    }

    @Test
    public void getHeatmapLinkData_outLinksAreQueriedEachAndSummed() {
        TimeWindow timeWindow = newTimeWindow();
        long slot = timeWindow.refineTimestamp(1788447600000L);
        Application from = new Application(APPLICATION_NAME, ServiceType.UNDEFINED);
        Application to = new Application("db1", ServiceType.UNKNOWN_DB);
        int dbType = ServiceType.UNKNOWN_DB.getCode();
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(List.of(new LinkKey(from, to)));
        when(linkResolver.resolveLinks(any(), any())).thenReturn(outLinks(
                new HeatmapOutLink(SERVICE_NAME, APPLICATION_NAME, ServiceType.STAND_ALONE.getCode(), List.of("db1"), dbType),
                new HeatmapOutLink(SERVICE_NAME, APPLICATION_NAME, ServiceType.TEST_STAND_ALONE.getCode(), List.of("db1"), dbType)));

        ArgumentCaptor<HeatmapLinkSearchKey> captor = ArgumentCaptor.forClass(HeatmapLinkSearchKey.class);
        when(heatmapChartDao.getHeatmapLinkData(captor.capture()))
                .thenReturn(List.of(new HeatmapResultCell(slot, 200, 3, "suc"), new HeatmapResultCell(slot, 200, 1, "fal")))
                .thenReturn(List.of(new HeatmapResultCell(slot, 200, 4, "suc"), new HeatmapResultCell(slot, 400, 2, "suc")));

        HeatMapData heatMapData = heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        List<HeatmapLinkSearchKey> keys = captor.getAllValues();
        assertEquals(2, keys.size());
        assertEquals(ServiceType.STAND_ALONE.getCode(), keys.get(0).getApplicationServiceType());
        assertEquals(ServiceType.TEST_STAND_ALONE.getCode(), keys.get(1).getApplicationServiceType());
        assertEquals(9, heatMapData.getHeatmapSummary().totalSuccessCount());
        assertEquals(1, heatMapData.getHeatmapSummary().totalFailCount());
    }

    @Test
    public void getHeatmapLinkData_noOutLinkSkipsDao() {
        TimeWindow timeWindow = newTimeWindow();
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("appB", ServiceType.STAND_ALONE);
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(List.of(new LinkKey(from, to)));

        HeatMapData heatMapData = heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        verify(heatmapChartDao, never()).getHeatmapLinkData(any());
        assertEquals(0, heatMapData.getHeatmapSummary().totalSuccessCount());
    }

    @Test
    public void getHeatmapLinkData_userCallerReadsInLinkTable() {
        TimeWindow timeWindow = newTimeWindow();
        long slot = timeWindow.refineTimestamp(1788447600000L);
        Application user = new Application(APPLICATION_NAME + "_STAND_ALONE", ServiceType.USER);
        Application to = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);

        ArgumentCaptor<HeatmapInLinkSearchKey> captor = ArgumentCaptor.forClass(HeatmapInLinkSearchKey.class);
        when(heatmapChartDao.getHeatmapInLinkData(captor.capture()))
                .thenReturn(List.of(new HeatmapResultCell(slot, 200, 3, "suc")));

        HeatMapData heatMapData = heatmapChartService.getHeatmapLinkData(user, to, timeWindow, 0, 10000);

        HeatmapInLinkSearchKey key = captor.getValue();
        assertEquals(IN_LINK_TABLE_NAME, key.getTableName());
        assertEquals(SERVICE_NAME, key.getServiceName());
        assertEquals(APPLICATION_NAME, key.getApplicationName());
        assertEquals(ServiceType.STAND_ALONE.getCode(), key.getApplicationServiceType());
        assertEquals(APPLICATION_NAME, key.getCallerApplicationName());
        assertEquals(ServiceType.USER.getCode(), key.getCallerServiceType());
        assertEquals(to.getService().getServiceUid(), key.getCallerServiceUid());
        assertEquals(3, heatMapData.getHeatmapSummary().totalSuccessCount());
        verifyNoInteractions(linkResolver);
    }

    @Test
    public void getHeatmapLinkData_wasTargetReadsInLinkTableWhenLinkTableIsEmpty() {
        TimeWindow timeWindow = newTimeWindow();
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("appB", ServiceType.STAND_ALONE);
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(List.of(new LinkKey(from, to)));

        ArgumentCaptor<HeatmapInLinkSearchKey> captor = ArgumentCaptor.forClass(HeatmapInLinkSearchKey.class);
        when(heatmapChartDao.getHeatmapInLinkData(captor.capture())).thenReturn(List.of());

        heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        HeatmapInLinkSearchKey key = captor.getValue();
        assertEquals(SERVICE_NAME, key.getServiceName());
        assertEquals("appB", key.getApplicationName());
        assertEquals(ServiceType.STAND_ALONE.getCode(), key.getApplicationServiceType());
        assertEquals(APPLICATION_NAME, key.getCallerApplicationName());
        assertEquals(ServiceType.STAND_ALONE.getCode(), key.getCallerServiceType());
        assertEquals(from.getService().getServiceUid(), key.getCallerServiceUid());
        verify(heatmapChartDao, never()).getHeatmapLinkData(any());
    }

    @Test
    public void getHeatmapLinkData_wasTargetReadsLinkTableFirst() {
        TimeWindow timeWindow = newTimeWindow();
        long slot = timeWindow.refineTimestamp(1788447600000L);
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("appB", ServiceType.STAND_ALONE);
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(List.of(new LinkKey(from, to)));
        when(linkResolver.resolveLinks(any(), any()))
                .thenReturn(outLinks(new HeatmapOutLink(SERVICE_NAME, APPLICATION_NAME, ServiceType.STAND_ALONE.getCode(), List.of("host1:8080"), null)));
        when(heatmapChartDao.getHeatmapLinkDataByTypeRange(any()))
                .thenReturn(List.of(new HeatmapResultCell(slot, 200, 3, "suc")));

        HeatMapData heatMapData = heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        assertEquals(3, heatMapData.getHeatmapSummary().totalSuccessCount());
        verify(heatmapChartDao, never()).getHeatmapInLinkData(any());
    }

    @Test
    public void getHeatmapLinkData_sharedHostLinkReadsInLinkTable() {
        TimeWindow timeWindow = newTimeWindow();
        long slot = timeWindow.refineTimestamp(1788447600000L);
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("appB", ServiceType.STAND_ALONE);
        List<LinkKey> unfilteredLinks = List.of(new LinkKey(from, to));
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(unfilteredLinks);
        when(linkResolver.resolveLinks(unfilteredLinks, timeWindow.getWindowRange()))
                .thenReturn(new HeatmapResolvedLinks(List.of(), unfilteredLinks));
        ArgumentCaptor<HeatmapInLinkSearchKey> captor = ArgumentCaptor.forClass(HeatmapInLinkSearchKey.class);
        when(heatmapChartDao.getHeatmapInLinkData(captor.capture()))
                .thenReturn(List.of(new HeatmapResultCell(slot, 200, 5, "suc")));

        HeatMapData heatMapData = heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        assertEquals(5, heatMapData.getHeatmapSummary().totalSuccessCount());
        assertEquals("appB", captor.getValue().getApplicationName());
        assertEquals(APPLICATION_NAME, captor.getValue().getCallerApplicationName());
        verify(heatmapChartDao, never()).getHeatmapLinkDataByTypeRange(any());
    }

    @Test
    public void getHeatmapLinkData_emptySharedHostLinkIsNotReadAgain() {
        TimeWindow timeWindow = newTimeWindow();
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("appB", ServiceType.STAND_ALONE);
        List<LinkKey> unfilteredLinks = List.of(new LinkKey(from, to));
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(unfilteredLinks);
        when(linkResolver.resolveLinks(unfilteredLinks, timeWindow.getWindowRange()))
                .thenReturn(new HeatmapResolvedLinks(List.of(), unfilteredLinks));
        when(heatmapChartDao.getHeatmapInLinkData(any())).thenReturn(List.of());

        heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        verify(heatmapChartDao, times(1)).getHeatmapInLinkData(any());
    }

    @Test
    public void getHeatmapLinkData_queueCallerUsesRequestedService() {
        TimeWindow timeWindow = newTimeWindow();
        Service consumerService = new Service("svcB", 7);
        ServiceType queueType = ServiceTypeFactory.of(8799, "QUEUE", "QUEUE", ServiceTypeProperty.QUEUE, ServiceTypeProperty.RECORD_STATISTICS);
        Application queue = new Application(consumerService, "topic", queueType);
        Application to = new Application(consumerService, "appB", ServiceType.STAND_ALONE);
        when(linkResolver.findUnfilteredLinks(queue, to, timeWindow)).thenReturn(List.of(new LinkKey(queue, to)));

        ArgumentCaptor<HeatmapInLinkSearchKey> captor = ArgumentCaptor.forClass(HeatmapInLinkSearchKey.class);
        when(heatmapChartDao.getHeatmapInLinkData(captor.capture())).thenReturn(List.of());

        heatmapChartService.getHeatmapLinkData(queue, to, timeWindow, 0, 10000);

        HeatmapInLinkSearchKey key = captor.getValue();
        assertEquals("svcB", key.getServiceName());
        assertEquals(7, key.getCallerServiceUid());
        assertEquals("topic", key.getCallerApplicationName());
    }

    @Test
    public void getHeatmapLinkData_inLinkTableIsReadWithUnfilteredLink() {
        TimeWindow timeWindow = newTimeWindow();
        Application drawnFrom = new Application("drawnA", ServiceType.UNDEFINED);
        Application drawnTo = new Application("drawnB", ServiceType.STAND_ALONE);
        Application from = new Application(new Service("svcA", 5), "appA", ServiceType.STAND_ALONE);
        Application to = new Application(new Service("svcB", 7), "appB", ServiceType.STAND_ALONE);
        LinkKey unfilteredLink = new LinkKey(from, to);
        when(linkResolver.findUnfilteredLinks(drawnFrom, drawnTo, timeWindow)).thenReturn(List.of(unfilteredLink, unfilteredLink));

        ArgumentCaptor<HeatmapInLinkSearchKey> captor = ArgumentCaptor.forClass(HeatmapInLinkSearchKey.class);
        when(heatmapChartDao.getHeatmapInLinkData(captor.capture())).thenReturn(List.of());

        heatmapChartService.getHeatmapLinkData(drawnFrom, drawnTo, timeWindow, 0, 10000);

        assertEquals(1, captor.getAllValues().size());
        HeatmapInLinkSearchKey key = captor.getValue();
        assertEquals("svcB", key.getServiceName());
        assertEquals("appB", key.getApplicationName());
        assertEquals(5, key.getCallerServiceUid());
        assertEquals("appA", key.getCallerApplicationName());
        assertEquals(ServiceType.STAND_ALONE.getCode(), key.getCallerServiceType());
    }

    @Test
    public void getHeatmapLinkData_elapsedTimeRangeOfOneBucketIsRejected() {
        TimeWindow timeWindow = newTimeWindow();
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("appB", ServiceType.STAND_ALONE);

        assertThrows(IllegalArgumentException.class, () -> heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 200));
        assertThrows(IllegalArgumentException.class, () -> heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 500, 500));
        verifyNoInteractions(linkResolver);
    }

    @Test
    public void getHeatmapLinkData_terminalTargetNeverReadsInLinkTable() {
        TimeWindow timeWindow = newTimeWindow();
        Application from = new Application(APPLICATION_NAME, ServiceType.STAND_ALONE);
        Application to = new Application("db1", ServiceType.UNKNOWN_DB);
        when(linkResolver.findUnfilteredLinks(from, to, timeWindow)).thenReturn(List.of());

        heatmapChartService.getHeatmapLinkData(from, to, timeWindow, 0, 10000);

        verify(linkResolver).findUnfilteredLinks(from, to, timeWindow);
        verify(heatmapChartDao, never()).getHeatmapInLinkData(any());
    }

    @Test
    public void getHeatmapDataFromAgentTable_agentLevel() {
        TimeWindow timeWindow = newTimeWindow();
        long slot = timeWindow.refineTimestamp(1788447600000L);

        ArgumentCaptor<HeatmapAgentSearchKey> captor = ArgumentCaptor.forClass(HeatmapAgentSearchKey.class);
        when(heatmapChartDao.getHeatmapDataFromAgentTable(captor.capture()))
                .thenReturn(List.of(
                        new HeatmapResultCell(slot, 200, 3, "suc"),
                        new HeatmapResultCell(slot, 200, 1, "fal"),
                        new HeatmapResultCell(slot, 400, 2, "suc")));

        HeatMapData heatMapData = heatmapChartService.getHeatmapDataFromAgentTable(SERVICE_NAME, APPLICATION_NAME, AGENT_ID, timeWindow, 0, 10000);

        verify(heatmapChartDao, times(1)).getHeatmapDataFromAgentTable(any());
        verify(heatmapChartDao, never()).getHeatmapAppData(any());

        HeatmapAgentSearchKey key = captor.getValue();
        assertEquals(TABLE_NAME, key.getTableName());
        assertEquals(SERVICE_NAME, key.getServiceName());
        assertEquals(APPLICATION_NAME, key.getApplicationName());
        assertEquals(AGENT_ID, key.getAgentId());
        assertEquals(timeWindow.getWindowRangeCount() * 50L * 2, key.getLimit());

        assertEquals(5, heatMapData.getHeatmapSummary().totalSuccessCount());
        assertEquals(1, heatMapData.getHeatmapSummary().totalFailCount());
    }

    @Test
    public void getHeatmapDataFromAgentTable_applicationLevel() {
        TimeWindow timeWindow = newTimeWindow();
        long slot = timeWindow.refineTimestamp(1788447600000L);

        ArgumentCaptor<HeatmapAgentSearchKey> captor = ArgumentCaptor.forClass(HeatmapAgentSearchKey.class);
        when(heatmapChartDao.getHeatmapDataFromAgentTable(captor.capture()))
                .thenReturn(List.of(
                        new HeatmapResultCell(slot, 200, 4, "suc"),
                        new HeatmapResultCell(slot, 600, 2, "fal")));

        HeatMapData heatMapData = heatmapChartService.getHeatmapDataFromAgentTable(SERVICE_NAME, APPLICATION_NAME, null, timeWindow, 0, 10000);

        HeatmapAgentSearchKey key = captor.getValue();
        assertNull(key.getAgentId());
        assertEquals(APPLICATION_NAME, key.getApplicationName());

        assertEquals(4, heatMapData.getHeatmapSummary().totalSuccessCount());
        assertEquals(2, heatMapData.getHeatmapSummary().totalFailCount());
    }

    @Test
    public void calculateTimeInterval() {

        assertEquals(200, heatmapChartService.calculateTimeInterval(0, 9000));
        assertEquals(300, heatmapChartService.calculateTimeInterval(0, 15000));
        assertEquals(200, heatmapChartService.calculateTimeInterval(10000, 15000));
        assertEquals(6020, heatmapChartService.calculateTimeInterval(10000, 305000));

        int min = 100;
        int max = 133333;
//        int timeInterval = heatmapChartService.calculateTimeInterval(min, max);
        int timeInterval = 211;

        int yAxis = min;
        yAxis += timeInterval;
        int i = 0;
        while (yAxis < max) {
            logger.info("index {} : {}", i, yAxis);
            yAxis += timeInterval;
            i++;
        }
        logger.info("index {} : {}", i, max);
        logger.info("=========end=========");

        logger.info("max - (yAxis - timeInterval)  : {}", max - (yAxis - timeInterval));
        logger.info("timeInterval : {}", timeInterval);
        logger.info("max : {}", max);
        logger.info("yAxis : {}", yAxis);
        logger.info("(yAxis - timeInterval)  : {}", yAxis - timeInterval);
    }

    @Test
    public void createElapsedTimeBucketInfoTest() {
        ElapsedTimeBucketInfo elapsedTimeBucketInfo = heatmapChartService.createElapsedTimeBucketInfo(0, 10000);
        assertEquals(200, elapsedTimeBucketInfo.timeInterval());
        assertEquals(200, elapsedTimeBucketInfo.min());
        assertEquals(10000, elapsedTimeBucketInfo.max());
        assertEquals(50, elapsedTimeBucketInfo.bucketList().size());
        List<Integer> bucketList = Arrays.asList(200, 400, 600, 800, 1000, 1200, 1400, 1600, 1800, 2000, 2200, 2400, 2600, 2800, 3000, 3200, 3400, 3600, 3800, 4000, 4200, 4400, 4600, 4800, 5000, 5200, 5400, 5600, 5800, 6000, 6200, 6400, 6600, 6800, 7000, 7200, 7400, 7600, 7800, 8000, 8200, 8400, 8600, 8800, 9000, 9200, 9400, 9600, 9800, 10000);
        assertEquals(bucketList, elapsedTimeBucketInfo.bucketList());
    }

    @Test
    public void createElapsedTimeBucketInfoTest2() {
        ElapsedTimeBucketInfo elapsedTimeBucketInfo = heatmapChartService.createElapsedTimeBucketInfo(133, 11234);
        assertEquals(226, elapsedTimeBucketInfo.timeInterval());
        assertEquals(133, elapsedTimeBucketInfo.min());
        assertEquals(11234, elapsedTimeBucketInfo.max());
        assertEquals(51, elapsedTimeBucketInfo.bucketList().size());
        List<Integer> bucketList = Arrays.asList(133, 359, 585, 811, 1037, 1263, 1489, 1715, 1941, 2167, 2393, 2619, 2845, 3071, 3297, 3523, 3749, 3975, 4201, 4427, 4653, 4879, 5105, 5331, 5557, 5783, 6009, 6235, 6461, 6687, 6913, 7139, 7365, 7591, 7817, 8043, 8269, 8495, 8721, 8947, 9173, 9399, 9625, 9851, 10077, 10303, 10529, 10755, 10981, 11207, 11234);
        assertEquals(bucketList, elapsedTimeBucketInfo.bucketList());
    }

    @Test
    public void createElapsedTimeBucketInfoTest3() {
        ElapsedTimeBucketInfo elapsedTimeBucketInfo = heatmapChartService.createElapsedTimeBucketInfo(300, 10000);
        assertEquals(200, elapsedTimeBucketInfo.timeInterval());
        assertEquals(300, elapsedTimeBucketInfo.min());
        assertEquals(10000, elapsedTimeBucketInfo.max());
        assertEquals(50, elapsedTimeBucketInfo.bucketList().size());
        List<Integer> bucketList = Arrays.asList(300, 500, 700, 900, 1100, 1300, 1500, 1700, 1900, 2100, 2300, 2500, 2700, 2900, 3100, 3300, 3500, 3700, 3900, 4100, 4300, 4500, 4700, 4900, 5100, 5300, 5500, 5700, 5900, 6100, 6300, 6500, 6700, 6900, 7100, 7300, 7500, 7700, 7900, 8100, 8300, 8500, 8700, 8900, 9100, 9300, 9500, 9700, 9900, 10000);
        assertEquals(bucketList, elapsedTimeBucketInfo.bucketList());
    }

    @Test
    public void createElapsedTimeBucketInfoTest4() {
        ElapsedTimeBucketInfo elapsedTimeBucketInfo = heatmapChartService.createElapsedTimeBucketInfo(355, 54123);
        assertEquals(1097, elapsedTimeBucketInfo.timeInterval());
        assertEquals(355, elapsedTimeBucketInfo.min());
        assertEquals(54123, elapsedTimeBucketInfo.max());
        assertEquals(51, elapsedTimeBucketInfo.bucketList().size());
        List<Integer> bucketList = Arrays.asList(355, 1452, 2549, 3646, 4743, 5840, 6937, 8034, 9131, 10228, 11325, 12422, 13519, 14616, 15713, 16810, 17907, 19004, 20101, 21198, 22295, 23392, 24489, 25586, 26683, 27780, 28877, 29974, 31071, 32168, 33265, 34362, 35459, 36556, 37653, 38750, 39847, 40944, 42041, 43138, 44235, 45332, 46429, 47526, 48623, 49720, 50817, 51914, 53011, 54108, 54123);
        assertEquals(bucketList, elapsedTimeBucketInfo.bucketList());
    }

    @Test
    public void bucketElapsedTimeTest() {
        int timeInterval = 200;
        int elapsedTime = 0;
        assertEquals(200, (((elapsedTime / timeInterval) + 1) * timeInterval));
        elapsedTime = 100;
        assertEquals(200, (((elapsedTime / timeInterval) + 1) * timeInterval));

        timeInterval = 300;
        elapsedTime = 500;
        assertEquals(600, (((elapsedTime / timeInterval) + 1) * timeInterval));
        elapsedTime = 666;
        assertEquals(900, (((elapsedTime / timeInterval) + 1) * timeInterval));
    }


    @Test
    public void mapToNextIntervalBucketTest() {
        assertEquals(20000, mapToNextIntervalBucket(2000000, 20000, 0, 200));
        assertEquals(50, mapToNextIntervalBucket(10, 20000, 50, 200));
        assertEquals(50, mapToNextIntervalBucket(50, 20000, 50, 200));


        assertEquals(10000, mapToNextIntervalBucket(9999, 20000, 0, 200));
        assertEquals(10000, mapToNextIntervalBucket(10000, 20000, 0, 200));
        assertEquals(10000, mapToNextIntervalBucket(10000, 20000, 200, 200));
        assertEquals(20000, mapToNextIntervalBucket(20000, 20000, 0, 400));
        assertEquals(20200, mapToNextIntervalBucket(20000, 20000, 200, 400));
        assertEquals(20200, mapToNextIntervalBucket(20200, 30000, 200, 400));
        assertEquals(20200, mapToNextIntervalBucket(20199, 30000, 200, 400));

        assertEquals(30240, mapToNextIntervalBucket(30000, 60000, 0, 315));
        assertEquals(630, mapToNextIntervalBucket(316, 60000, 0, 315));
        assertEquals(30025, mapToNextIntervalBucket(30000, 60000, 100, 315));
        assertEquals(415, mapToNextIntervalBucket(101, 60000, 100, 315));
        assertEquals(30025, mapToNextIntervalBucket(30025, 60000, 100, 315));
        assertEquals(30025, mapToNextIntervalBucket(30024, 60000, 100, 315));

        assertEquals(400, mapToNextIntervalBucket(400, 1000, 200, 200));
    }

    protected int mapToNextIntervalBucket(int value, int max, int startValue, int interval) {
        if (value > max) {
            return max;
        } else if (value <= startValue) {
            return startValue;
        } else {
            return (((((value - startValue - 1) / interval) + 1) * interval) + startValue);
        }
    }

    @Test
    public void findLargestMultipleBelowTest() {
        assertEquals(9800, findLargestMultipleBelow(10000, 0, 200));
        assertEquals(9800, findLargestMultipleBelow(10000, 200, 200));
        assertEquals(19600, findLargestMultipleBelow(20000, 0, 400));
        assertEquals(19800, findLargestMultipleBelow(20000, 200, 400));
        assertEquals(29925, findLargestMultipleBelow(30000, 0, 315));
        assertEquals(29710, findLargestMultipleBelow(30000, 100, 315));
    }

    protected int findLargestMultipleBelow(int upperBound, int startValue, int interval) {
        if (interval <= 0) {
            throw new IllegalArgumentException("interval must be greater than 0");
        }

        int largestDivisible = startValue + ((upperBound - startValue - 1) / interval) * interval;
        return largestDivisible;
    }

}
