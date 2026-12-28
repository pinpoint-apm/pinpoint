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
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapResolvedLinks;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapOutLink;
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
 * out links : what the collector stored for the link. a caller stores the address it called,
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
    // a link to a WAS through a shared host has no out link, it is returned as inLinks
    public HeatmapResolvedLinks resolveLinks(List<LinkKey> unfilteredLinks, Range range) {
        final List<HeatmapOutLink> outLinks = new ArrayList<>();
        final List<LinkKey> inLinks = new ArrayList<>();
        final Map<Application, List<Application>> callerTargets = new LinkedHashMap<>();
        for (LinkKey link : unfilteredLinks) {
            if (isStoredWithHost(link)) {
                callerTargets.computeIfAbsent(link.getFrom(), key -> new ArrayList<>()).add(link.getTo());
            } else {
                outLinks.add(newOutLink(link));
            }
        }
        // one out link for each caller, with the hosts of all its targets
        for (Map.Entry<Application, List<Application>> entry : callerTargets.entrySet()) {
            final Application from = entry.getKey();
            final List<Application> targets = entry.getValue();
            final Set<AcceptApplication> acceptApplications = hostApplicationMapDao.findAcceptApplicationName(from, range);
            final Map<Application, Set<String>> targetHosts = findTargetHosts(targets, acceptApplications);
            final boolean sharedWas = hasSharedWas(targetHosts, acceptApplications);
            final Set<String> hosts = new LinkedHashSet<>();
            for (Application target : targetHosts.keySet()) {
                // every WAS target is read from the in link table, a host they share would count its calls twice.
                // an alias has no in link
                if (sharedWas && !target.getServiceType().isAlias()) {
                    inLinks.add(new LinkKey(from, target));
                } else {
                    hosts.addAll(targetHosts.get(target));
                }
            }
            logger.debug("accept hosts. from:{} targets:{} range:{} hosts:{} inLinks:{}", from, targets, range, hosts, inLinks);
            // empty : the host mapping of the range is not stored, or every target is a shared host link
            if (!hosts.isEmpty()) {
                // TODO only rpc clients are searched. RpcCallProcessor also maps a queue destination to a WAS,
                //  e.g. a consumer whose end point is the address of the broker. that link has no heatmap
                outLinks.add(newOutLink(from, List.copyOf(hosts), null));
            }
        }
        return new HeatmapResolvedLinks(outLinks, inLinks);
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

    private HeatmapOutLink newOutLink(LinkKey link) {
        final Application to = link.getTo();
        // -> UNKNOWN : a rpc call that no application accepted, see RpcCallProcessor. e.g. appA -> external.com:443
        if (to.getServiceType().isUnknown()) {
            return newOutLink(link.getFrom(), List.of(to.getApplicationName()), null);
        }
        // others : the name and the type of the target. e.g. appA -> db1(MYSQL), topic -> appB(TOMCAT)
        return newOutLink(link.getFrom(), List.of(to.getApplicationName()), (int) to.getServiceType().getCode());
    }

    private HeatmapOutLink newOutLink(Application from, List<String> destinations, @Nullable Integer destinationServiceType) {
        return new HeatmapOutLink(from.getService().getServiceName(), from.getApplicationName(), from.getServiceType().getCode(),
                destinations, destinationServiceType);
    }

    // addresses of each target that the caller called, from the host mapping. e.g. appB : [host1:8080, host2:8080]
    private Map<Application, Set<String>> findTargetHosts(List<Application> targets, Set<AcceptApplication> acceptApplications) {
        final Map<Application, Set<String>> targetHosts = new LinkedHashMap<>();
        for (Application target : targets) {
            targetHosts.put(target, new LinkedHashSet<>());
        }
        for (AcceptApplication acceptApplication : acceptApplications) {
            final Set<String> hosts = targetHosts.get(acceptApplication.getApplication());
            if (hosts != null) {
                hosts.add(acceptApplication.getHost());
            }
        }
        return targetHosts;
    }

    // true : a host of a WAS target is also accepted by an application that is not a target.
    // the stored rows of a host cannot be split by its accept applications, e.g. a gateway address accepted by appB and appC
    private boolean hasSharedWas(Map<Application, Set<String>> targetHosts, Set<AcceptApplication> acceptApplications) {
        for (AcceptApplication acceptApplication : acceptApplications) {
            final Application other = acceptApplication.getApplication();
            if (targetHosts.containsKey(other) || other.getServiceType().isAlias()) {
                continue;
            }
            for (Map.Entry<Application, Set<String>> entry : targetHosts.entrySet()) {
                // an alias has no in link
                if (!entry.getKey().getServiceType().isAlias() && entry.getValue().contains(acceptApplication.getHost())) {
                    return true;
                }
            }
        }
        return false;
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
