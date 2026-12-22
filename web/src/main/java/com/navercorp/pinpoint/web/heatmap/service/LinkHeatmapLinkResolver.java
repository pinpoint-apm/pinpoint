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
import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.web.applicationmap.map.LinkSelector;
import com.navercorp.pinpoint.web.applicationmap.map.LinkSelectorFactory;
import com.navercorp.pinpoint.web.applicationmap.map.LinkSelectorType;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapStoredLink;
import com.navercorp.pinpoint.web.security.ServerMapDataFilter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Finds how a link drawn on the server map is stored, using hbase.
 * <p>
 * stored links : what the collector stored for the link. a caller stores the address it called,
 * not the name of the WAS. e.g. appA -> appB is stored as appA -> host1:8080
 * <p>
 * unfiltered links : needed only with a ServerMapDataFilter. the filter may draw an application differently
 * from how it is stored, so the requested link is not an unfiltered one, and several may be drawn as one.
 * e.g. appA(TOMCAT) -> appB and appA(SPRING_BOOT) -> appB drawn as appA -> appB
 */
@Component
public class LinkHeatmapLinkResolver {

    private final Logger logger = LogManager.getLogger(this.getClass());

    private final LinkSelectorFactory linkSelectorFactory;
    private final HostApplicationMapDao hostApplicationMapDao;
    @Nullable
    private final ServerMapDataFilter serverMapDataFilter;

    public LinkHeatmapLinkResolver(LinkSelectorFactory linkSelectorFactory,
                                   HostApplicationMapDao hostApplicationMapDao,
                                   Optional<ServerMapDataFilter> serverMapDataFilter) {
        this.linkSelectorFactory = Objects.requireNonNull(linkSelectorFactory, "linkSelectorFactory");
        this.hostApplicationMapDao = Objects.requireNonNull(hostApplicationMapDao, "hostApplicationMapDao");
        this.serverMapDataFilter = Objects.requireNonNull(serverMapDataFilter, "serverMapDataFilter").orElse(null);
    }

    // how the collector stored the unfiltered links
    public List<HeatmapStoredLink> findStoredLinks(List<LinkKey> unfilteredLinks, Range range) {
        final List<HeatmapStoredLink> storedLinks = new ArrayList<>();
        final List<LinkKey> hostLinks = new ArrayList<>();
        for (LinkKey link : unfilteredLinks) {
            if (isStoredWithHost(link)) {
                hostLinks.add(link);
            } else {
                storedLinks.add(newStoredLink(link));
            }
        }
        storedLinks.addAll(findHostStoredLinks(hostLinks, range));
        return storedLinks;
    }

    // true : stored with the type of the rpc client the caller used, which hbase does not have.
    // e.g. appA -> host1:8080(HTTP_CLIENT)
    public boolean isRpcDestination(HeatmapStoredLink link) {
        return link.destinationServiceType() == null;
    }

    // -> WAS : the caller stored the address it called, RpcCallProcessor draws it as the WAS that accepted it.
    // e.g. appA -> appB is stored as appA -> host1:8080
    // queue -> WAS is not : the queue stored the name of the consumer
    // -> alias (deprecated) : also drawn from the address the caller stored
    private boolean isStoredWithHost(LinkKey link) {
        if (link.getFrom().getServiceType().isQueue()) {
            return false;
        }
        final ServiceType toServiceType = link.getTo().getServiceType();
        return toServiceType.isWas() || toServiceType.isAlias();
    }

    private HeatmapStoredLink newStoredLink(LinkKey link) {
        final Application to = link.getTo();
        // -> UNKNOWN : a rpc call that no application accepted, see RpcCallProcessor. e.g. appA -> external.com:443
        if (to.getServiceType().isUnknown()) {
            return newStoredLink(link.getFrom(), List.of(to.getApplicationName()), null);
        }
        // others : the name and the type of the target. e.g. appA -> db1(MYSQL), topic -> appB(TOMCAT)
        return newStoredLink(link.getFrom(), List.of(to.getApplicationName()), (int) to.getServiceType().getCode());
    }

    private HeatmapStoredLink newStoredLink(Application from, List<String> destinations, @Nullable Integer destinationServiceType) {
        return new HeatmapStoredLink(from.getService().getServiceName(), from.getApplicationName(), from.getServiceType().getCode(),
                destinations, destinationServiceType);
    }

    // one stored link for each caller, with the hosts of all its targets
    private List<HeatmapStoredLink> findHostStoredLinks(List<LinkKey> hostLinks, Range range) {
        final Map<Application, List<Application>> targetMap = new LinkedHashMap<>();
        for (LinkKey link : hostLinks) {
            targetMap.computeIfAbsent(link.getFrom(), key -> new ArrayList<>()).add(link.getTo());
        }
        final List<HeatmapStoredLink> storedLinks = new ArrayList<>();
        for (Map.Entry<Application, List<Application>> entry : targetMap.entrySet()) {
            final Application from = entry.getKey();
            final Set<String> hosts = findHosts(from, entry.getValue(), range);
            // empty : the host mapping of the range is not stored
            if (!hosts.isEmpty()) {
                // TODO only rpc clients are searched. RpcCallProcessor also maps a queue destination to a WAS,
                //  e.g. a consumer whose end point is the address of the broker. that link has no heatmap
                storedLinks.add(newStoredLink(from, List.copyOf(hosts), null));
            }
        }
        return storedLinks;
    }

    // addresses of the targets that `from` called, from the host mapping. e.g. appA -> appB : [host1:8080, host2:8080]
    private Set<String> findHosts(Application from, List<Application> targets, Range range) {
        final Set<AcceptApplication> acceptApplications = hostApplicationMapDao.findAcceptApplicationName(from, range);
        final Set<String> hosts = new LinkedHashSet<>();
        for (AcceptApplication acceptApplication : acceptApplications) {
            if (targets.contains(acceptApplication.getApplication())) {
                hosts.add(acceptApplication.getHost());
            }
        }
        logger.debug("accept hosts. from:{} targets:{} range:{} hosts:{}", from, targets, range, hosts);
        logSharedHosts(from, targets, range, hosts, acceptApplications);
        return hosts;
    }

    // the stored rows of a host cannot be split by its accept applications, each of them is given every row of the host.
    // e.g. a gateway address accepted by appB and appC
    private void logSharedHosts(Application from, List<Application> targets, Range range, Set<String> hosts, Set<AcceptApplication> acceptApplications) {
        if (!logger.isInfoEnabled()) {
            return;
        }
        for (AcceptApplication acceptApplication : acceptApplications) {
            final Application other = acceptApplication.getApplication();
            if (targets.contains(other) || other.getServiceType().isAlias()) {
                continue;
            }
            if (hosts.contains(acceptApplication.getHost())) {
                logger.info("host accepted by several applications. from:{} targets:{} host:{} other:{} range:{}",
                        from, targets, acceptApplication.getHost(), other, range);
            }
        }
    }

    // the requested link itself, unless ServerMapDataFilter filters an application of it.
    // filtered : searched in the same order as the link histogram, and the filter picks the unfiltered links of the request
    public List<LinkKey> findUnfilteredLinks(Application from, Application to, TimeWindow timeWindow) {
        if (isUnfiltered(from, to)) {
            return List.of(new LinkKey(from, to));
        }
        // out search of the from node first, in search of the to node as fallback
        final List<LinkKey> outLinks = filterLinks(selectOutLink(from, timeWindow), from, to);
        if (!outLinks.isEmpty()) {
            return outLinks;
        }
        return filterLinks(selectInLink(to, timeWindow), from, to);
    }

    private boolean isUnfiltered(Application from, Application to) {
        if (serverMapDataFilter == null) {
            return true;
        }
        return !serverMapDataFilter.filter(from) && !serverMapDataFilter.filter(to);
    }

    private LinkDataMap selectOutLink(Application from, TimeWindow timeWindow) {
        final LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(LinkSelectorType.UNIDIRECTIONAL);
        final LinkDataDuplexMap linkDataDuplexMap = linkSelector.select(List.of(from), timeWindow, 1, 0);
        return linkDataDuplexMap.getOutLinkDataMap();
    }

    private LinkDataMap selectInLink(Application to, TimeWindow timeWindow) {
        final LinkSelector linkSelector = linkSelectorFactory.createLinkSelector(LinkSelectorType.UNIDIRECTIONAL);
        final LinkDataDuplexMap linkDataDuplexMap = linkSelector.select(List.of(to), timeWindow, 0, 1);
        return linkDataDuplexMap.getInLinkDataMap();
    }

    private List<LinkKey> filterLinks(LinkDataMap linkDataMap, Application from, Application to) {
        final LinkDataMap found = serverMapDataFilter.linkDataFiltering(linkDataMap, from, to);
        final List<LinkKey> links = new ArrayList<>(found.size());
        for (LinkData linkData : found.getLinkDataList()) {
            links.add(new LinkKey(linkData.getFromApplication(), linkData.getToApplication()));
        }
        return links;
    }
}
