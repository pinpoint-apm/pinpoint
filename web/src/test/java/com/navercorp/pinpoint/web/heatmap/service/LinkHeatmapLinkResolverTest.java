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

package com.navercorp.pinpoint.web.heatmap.service;

import com.navercorp.pinpoint.applicationmap.dao.HostApplicationMapDao;
import com.navercorp.pinpoint.applicationmap.link.LinkKey;
import com.navercorp.pinpoint.applicationmap.map.AcceptApplication;
import com.navercorp.pinpoint.applicationmap.rawdata.LinkData;
import com.navercorp.pinpoint.applicationmap.rawdata.LinkDataDuplexMap;
import com.navercorp.pinpoint.applicationmap.rawdata.LinkDataMap;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.common.server.uid.Service;
import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.common.trace.ServiceTypeFactory;
import com.navercorp.pinpoint.common.trace.ServiceTypeProperty;
import com.navercorp.pinpoint.web.applicationmap.map.LinkSelector;
import com.navercorp.pinpoint.web.applicationmap.map.LinkSelectorFactory;
import com.navercorp.pinpoint.web.applicationmap.map.LinkSelectorType;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapResolvedLinks;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapOutLink;
import com.navercorp.pinpoint.web.security.ServerMapDataFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LinkHeatmapLinkResolverTest {

    private final TimeWindow timeWindow = new TimeWindow(Range.between(0, 600_000));
    private final Range range = timeWindow.getWindowRange();
    private static final int WAS_TYPE = ServiceType.STAND_ALONE.getCode();
    private static final String DEFAULT_SERVICE = Service.DEFAULT.getServiceName();

    private final Application appA = new Application("appA", ServiceType.STAND_ALONE);
    private final Application appB = new Application("appB", ServiceType.STAND_ALONE);
    private final Application appC = new Application("appC", ServiceType.STAND_ALONE);
    // requested with a type that differs from the stored one
    private final Application drawnA = new Application("appA", ServiceType.UNDEFINED);
    private final Application drawnB = new Application("appB", ServiceType.UNDEFINED);

    @Mock
    private LinkSelectorFactory linkSelectorFactory;
    @Mock
    private LinkSelector linkSelector;
    @Mock
    private HostApplicationMapDao hostApplicationMapDao;
    @Mock
    private ServerMapDataFilter serverMapDataFilter;

    private LinkHeatmapLinkResolver resolver;
    private LinkHeatmapLinkResolver filteringResolver;

    @BeforeEach
    void setUp() {
        resolver = new LinkHeatmapLinkResolver(linkSelectorFactory, hostApplicationMapDao, Optional.empty());
        filteringResolver = new LinkHeatmapLinkResolver(linkSelectorFactory, hostApplicationMapDao, Optional.of(serverMapDataFilter));
    }

    @Test
    void wasTargetIsStoredWithItsHostsAsRpc() {
        when(hostApplicationMapDao.findAcceptApplicationName(appA, range)).thenReturn(Set.of(
                new AcceptApplication("b1:8080", appB),
                new AcceptApplication("b2:8080", appB),
                new AcceptApplication("c1:8080", appC)));

        List<HeatmapOutLink> outLinks = resolver.resolveLinks(List.of(new LinkKey(appA, appB)), range).outLinks();

        assertThat(outLinks).hasSize(1);
        HeatmapOutLink outLink = outLinks.get(0);
        assertThat(outLink.serviceName()).isEqualTo(DEFAULT_SERVICE);
        assertThat(outLink.applicationName()).isEqualTo("appA");
        assertThat(outLink.applicationServiceType()).isEqualTo(WAS_TYPE);
        assertThat(outLink.destinations()).containsExactlyInAnyOrder("b1:8080", "b2:8080");
        assertThat(outLink.destinationServiceType()).isNull();
    }

    @Test
    void aliasTargetIsStoredWithItsHostsAsRpc() {
        ServiceType aliasType = ServiceTypeFactory.of(9204, "ALIAS_TYPE", ServiceTypeProperty.ALIAS);
        Application alias = new Application("es", aliasType);
        when(hostApplicationMapDao.findAcceptApplicationName(appA, range)).thenReturn(Set.of(
                new AcceptApplication("es1:9200", alias)));

        assertThat(resolver.resolveLinks(List.of(new LinkKey(appA, alias)), range).outLinks())
                .containsExactly(new HeatmapOutLink(DEFAULT_SERVICE, "appA", WAS_TYPE, List.of("es1:9200"), null));
    }

    @Test
    void wasTargetWithoutHostHasNoOutLink() {
        when(hostApplicationMapDao.findAcceptApplicationName(appA, range)).thenReturn(Set.of());

        assertThat(resolver.resolveLinks(List.of(new LinkKey(appA, appB)), range).outLinks()).isEmpty();
    }

    @Test
    void hostsOfUnfilteredWasTargetsAreOneOutLink() {
        Application testAppB = new Application("appB", ServiceType.TEST_STAND_ALONE);
        when(hostApplicationMapDao.findAcceptApplicationName(appA, range)).thenReturn(Set.of(
                new AcceptApplication("b1:8080", appB),
                new AcceptApplication("b1:8080", testAppB),
                new AcceptApplication("b2:8080", testAppB)));

        List<HeatmapOutLink> outLinks = resolver.resolveLinks(List.of(new LinkKey(appA, appB), new LinkKey(appA, testAppB)), range).outLinks();

        assertThat(outLinks).hasSize(1);
        assertThat(outLinks.get(0).destinations()).containsExactlyInAnyOrder("b1:8080", "b2:8080");
        // the host mapping of a caller is read once
        verify(hostApplicationMapDao, times(1)).findAcceptApplicationName(appA, range);
    }

    @Test
    void sharedHostLinkIsSplitFromOutLinks() {
        when(hostApplicationMapDao.findAcceptApplicationName(appA, range)).thenReturn(Set.of(
                new AcceptApplication("gw:80", appB),
                new AcceptApplication("gw:80", appC)));
        LinkKey link = new LinkKey(appA, appB);

        HeatmapResolvedLinks resolvedLinks = resolver.resolveLinks(List.of(link), range);

        assertThat(resolvedLinks.outLinks()).isEmpty();
        assertThat(resolvedLinks.inLinks()).containsExactly(link);
    }

    @Test
    void everyWasTargetIsSplitWhenOneHasSharedHost() {
        Application appD = new Application("appD", ServiceType.STAND_ALONE);
        when(hostApplicationMapDao.findAcceptApplicationName(appA, range)).thenReturn(Set.of(
                new AcceptApplication("gw:80", appB),
                new AcceptApplication("gw:80", appC),
                new AcceptApplication("b1:8080", appB),
                new AcceptApplication("b1:8080", appD)));
        LinkKey linkB = new LinkKey(appA, appB);
        LinkKey linkD = new LinkKey(appA, appD);

        HeatmapResolvedLinks resolvedLinks = resolver.resolveLinks(List.of(linkB, linkD), range);

        assertThat(resolvedLinks.outLinks()).isEmpty();
        assertThat(resolvedLinks.inLinks()).containsExactly(linkB, linkD);
    }

    @Test
    void hostOfOneApplicationIsNotSplit() {
        when(hostApplicationMapDao.findAcceptApplicationName(appA, range)).thenReturn(Set.of(
                new AcceptApplication("b1:8080", appB),
                new AcceptApplication("c1:8080", appC)));

        HeatmapResolvedLinks resolvedLinks = resolver.resolveLinks(List.of(new LinkKey(appA, appB)), range);

        assertThat(resolvedLinks.outLinks())
                .containsExactly(new HeatmapOutLink(DEFAULT_SERVICE, "appA", WAS_TYPE, List.of("b1:8080"), null));
        assertThat(resolvedLinks.inLinks()).isEmpty();
    }

    @Test
    void terminalTargetIsStoredWithItsNameAndType() {
        Application db = new Application("db1", ServiceType.UNKNOWN_DB);

        assertThat(resolver.resolveLinks(List.of(new LinkKey(appA, db)), range).outLinks())
                .containsExactly(new HeatmapOutLink(DEFAULT_SERVICE, "appA", WAS_TYPE, List.of("db1"), (int) ServiceType.UNKNOWN_DB.getCode()));
        verifyNoInteractions(hostApplicationMapDao);
    }

    @Test
    void unknownTargetIsStoredWithItsNameAsRpc() {
        Application unknown = new Application("external:80", ServiceType.UNKNOWN);

        assertThat(resolver.resolveLinks(List.of(new LinkKey(appA, unknown)), range).outLinks())
                .containsExactly(new HeatmapOutLink(DEFAULT_SERVICE, "appA", WAS_TYPE, List.of("external:80"), null));
        verifyNoInteractions(hostApplicationMapDao);
    }

    @Test
    void destinationWithoutTypeIsRpc() {
        assertThat(new HeatmapOutLink(DEFAULT_SERVICE, "appA", WAS_TYPE, List.of("b1:8080"), null).isRpcDestination()).isTrue();
        assertThat(new HeatmapOutLink(DEFAULT_SERVICE, "appA", WAS_TYPE, List.of("db1"), (int) ServiceType.UNKNOWN_DB.getCode()).isRpcDestination()).isFalse();
    }

    @Test
    void queueCallerIsStoredWithNameAndTypeOfConsumer() {
        ServiceType queueType = ServiceTypeFactory.of(8799, "QUEUE", "QUEUE", ServiceTypeProperty.QUEUE, ServiceTypeProperty.RECORD_STATISTICS);
        Application queue = new Application("topic", queueType);

        assertThat(resolver.resolveLinks(List.of(new LinkKey(queue, appB)), range).outLinks())
                .containsExactly(new HeatmapOutLink(DEFAULT_SERVICE, "topic", 8799, List.of("appB"), WAS_TYPE));
        verifyNoInteractions(hostApplicationMapDao);
    }

    @Test
    void requestedLinkIsReturnedWithoutFilter() {
        assertThat(resolver.findUnfilteredLinks(appA, appB, timeWindow)).containsExactly(new LinkKey(appA, appB));
        verifyNoInteractions(linkSelectorFactory);
    }

    @Test
    void notFilteredApplicationsNeedNoSearch() {
        when(serverMapDataFilter.filter(appA)).thenReturn(false);
        when(serverMapDataFilter.filter(appB)).thenReturn(false);

        assertThat(filteringResolver.findUnfilteredLinks(appA, appB, timeWindow)).containsExactly(new LinkKey(appA, appB));
        verifyNoInteractions(linkSelectorFactory);
    }

    @Test
    void filteredTargetUsesOutSearch() {
        Application testAppB = new Application("appB", ServiceType.TEST_STAND_ALONE);
        when(serverMapDataFilter.filter(appA)).thenReturn(false);
        when(serverMapDataFilter.filter(drawnB)).thenReturn(true);
        when(linkSelectorFactory.createLinkSelector(LinkSelectorType.UNIDIRECTIONAL)).thenReturn(linkSelector);
        LinkDataDuplexMap outResult = new LinkDataDuplexMap();
        when(linkSelector.select(List.of(appA), timeWindow, 1, 0)).thenReturn(outResult);
        when(serverMapDataFilter.linkDataFiltering(outResult.getOutLinkDataMap(), appA, drawnB))
                .thenReturn(linkDataMap(new LinkData(appA, appB), new LinkData(appA, testAppB)));

        assertThat(filteringResolver.findUnfilteredLinks(appA, drawnB, timeWindow))
                .containsExactlyInAnyOrder(new LinkKey(appA, appB), new LinkKey(appA, testAppB));
    }

    @Test
    void filteredCallerFallsBackToInSearch() {
        Application testAppA = new Application("appA", ServiceType.TEST_STAND_ALONE);
        when(serverMapDataFilter.filter(drawnA)).thenReturn(true);
        when(linkSelectorFactory.createLinkSelector(LinkSelectorType.UNIDIRECTIONAL)).thenReturn(linkSelector);
        LinkDataDuplexMap outResult = new LinkDataDuplexMap();
        LinkDataDuplexMap inResult = new LinkDataDuplexMap();
        when(linkSelector.select(List.of(drawnA), timeWindow, 1, 0)).thenReturn(outResult);
        when(linkSelector.select(List.of(appB), timeWindow, 0, 1)).thenReturn(inResult);
        when(serverMapDataFilter.linkDataFiltering(any(LinkDataMap.class), any(), any())).thenReturn(new LinkDataMap());
        when(serverMapDataFilter.linkDataFiltering(inResult.getInLinkDataMap(), drawnA, appB))
                .thenReturn(linkDataMap(new LinkData(appA, appB), new LinkData(testAppA, appB)));

        assertThat(filteringResolver.findUnfilteredLinks(drawnA, appB, timeWindow))
                .containsExactlyInAnyOrder(new LinkKey(appA, appB), new LinkKey(testAppA, appB));
    }

    private LinkDataMap linkDataMap(LinkData... linkDataList) {
        LinkDataMap linkDataMap = new LinkDataMap();
        for (LinkData linkData : linkDataList) {
            linkDataMap.addLinkData(linkData);
        }
        return linkDataMap;
    }
}
