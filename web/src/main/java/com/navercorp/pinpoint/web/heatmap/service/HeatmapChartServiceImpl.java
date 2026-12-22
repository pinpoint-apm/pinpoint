/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.web.heatmap.service;

import com.navercorp.pinpoint.applicationmap.link.LinkKey;
import com.navercorp.pinpoint.common.server.bo.Application;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import com.navercorp.pinpoint.common.profiler.logging.ThrottledLogger;
import com.navercorp.pinpoint.common.server.util.StringPrecondition;
import com.navercorp.pinpoint.common.trace.ServiceType;
import com.navercorp.pinpoint.common.trace.ServiceTypeCategory;
import com.navercorp.pinpoint.web.heatmap.dao.HeatmapChartDao;
import com.navercorp.pinpoint.web.heatmap.util.TimeSeriesBuilder;
import com.navercorp.pinpoint.web.heatmap.vo.ElapsedTimeBucketInfo;
import com.navercorp.pinpoint.web.heatmap.vo.HeatMapData;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapAgentSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapCell;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapInLinkSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapLinkTypeRangeSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapResultCell;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapSearchKey;
import com.navercorp.pinpoint.web.heatmap.vo.HeatmapStoredLink;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * @author minwoo-jung
 */
@Service
public class HeatmapChartServiceImpl implements HeatmapChartService {

    private final Logger logger = LogManager.getLogger(this.getClass());

    private static final String POSTFIX_SORT_KEY_SUCCESS = "#suc";
    private static final String POSTFIX_SORT_KEY_FAIL = "#fal";
    // result column values, same as the sortKey suffix
    private static final String RESULT_SUCCESS = "suc";
    private static final String RESULT_FAIL = "fal";

    private static final int YAXIS_CELL_MAXCOUNT = 50;
    private static final int MIN_INTERVAL_FOR_ELAPSED_TIME = 200;
    // findLargestMultipleBelow needs two buckets
    private static final int MIN_BUCKET_COUNT = 2;

    // counts how often the link table had no row and the in link table was read instead
    private final ThrottledLogger inLinkFallbackLogger = ThrottledLogger.getIntervalLogger(logger);

    private final HeatmapChartDao heatmapChartDao;
    private final String applicationTableName;
    private final String agentTableName;
    private final String linkTableName;
    private final String inLinkTableName;
    // optional, its usage is not decided yet. true : the in link table is also read
    private final boolean inLinkEnabled;
    private final LinkHeatmapLinkResolver linkResolver;

    public HeatmapChartServiceImpl(HeatmapChartDao heatmapChartDao,
                                   LinkHeatmapLinkResolver linkResolver,
                                   @Value("${pinpoint.web.heatmap.application.table.name:heatmapStatApp}") String applicationTableName,
                                   @Value("${pinpoint.web.heatmap.agent.table.name:heatmapStat}") String agentTableName,
                                   @Value("${pinpoint.web.heatmap.link.table.name:heatmapStatLink}") String linkTableName,
                                   @Value("${pinpoint.web.heatmap.in-link.table.name:heatmapStatInLink}") String inLinkTableName,
                                   @Value("${pinpoint.web.heatmap.in-link.enabled:false}") boolean inLinkEnabled) {
        this.heatmapChartDao = Objects.requireNonNull(heatmapChartDao, "heatmapChartDao");
        this.linkResolver = Objects.requireNonNull(linkResolver, "linkResolver");
        this.applicationTableName = StringPrecondition.requireHasLength(applicationTableName, "applicationTableName");
        this.agentTableName = StringPrecondition.requireHasLength(agentTableName, "agentTableName");
        this.linkTableName = StringPrecondition.requireHasLength(linkTableName, "linkTableName");
        this.inLinkTableName = StringPrecondition.requireHasLength(inLinkTableName, "inLinkTableName");
        this.inLinkEnabled = inLinkEnabled;
    }

    @Override
    public HeatMapData getHeatmapAppData(String serviceName, String applicationName, TimeWindow timeWindow, int minElapsedTime, int maxElapsedTime) {
        ElapsedTimeBucketInfo elapsedTimeBucketInfo = createElapsedTimeBucketInfo(minElapsedTime, maxElapsedTime);
        String sortKeyPrefix = serviceName + "#" +applicationName;
        HeatmapSearchKey heatmapSearchKey = new HeatmapSearchKey(applicationTableName,
                                                                 sortKeyPrefix + POSTFIX_SORT_KEY_SUCCESS,
                                                                 timeWindow,
                                                                 elapsedTimeBucketInfo.timeInterval(),
                                                                 elapsedTimeBucketInfo.min(),
                                                                 elapsedTimeBucketInfo.max(),
                                                                 elapsedTimeBucketInfo.findLargestMultipleBelow(),
                                                                 elapsedTimeBucketInfo.bucketList().size());
        List<HeatmapCell> successHeatmapAppData = heatmapChartDao.getHeatmapAppData(heatmapSearchKey);

        heatmapSearchKey = new HeatmapSearchKey(applicationTableName,
                                                sortKeyPrefix + POSTFIX_SORT_KEY_FAIL,
                                                timeWindow,
                                                elapsedTimeBucketInfo.timeInterval(),
                                                elapsedTimeBucketInfo.min(),
                                                elapsedTimeBucketInfo.max(),
                                                elapsedTimeBucketInfo.findLargestMultipleBelow(),
                                                elapsedTimeBucketInfo.bucketList().size());
        List<HeatmapCell> failHeatmapAppData = heatmapChartDao.getHeatmapAppData(heatmapSearchKey);

        return createHeatmapData(timeWindow, successHeatmapAppData, failHeatmapAppData, elapsedTimeBucketInfo);
    }

    @Override
    public HeatMapData getHeatmapDataFromAgentTable(String serviceName, String applicationName, String agentId, TimeWindow timeWindow, int minElapsedTime, int maxElapsedTime) {
        ElapsedTimeBucketInfo bucketInfo = createElapsedTimeBucketInfo(minElapsedTime, maxElapsedTime);
        HeatmapAgentSearchKey searchKey = new HeatmapAgentSearchKey(agentTableName, serviceName, applicationName, agentId,
                timeWindow, bucketInfo);
        List<HeatmapResultCell> resultCells = heatmapChartDao.getHeatmapDataFromAgentTable(searchKey);

        List<HeatmapCell> successData = filterByResult(resultCells, RESULT_SUCCESS);
        List<HeatmapCell> failData = filterByResult(resultCells, RESULT_FAIL);
        return createHeatmapData(timeWindow, successData, failData, bucketInfo);
    }

    @Override
    public HeatMapData getHeatmapLinkData(Application from, Application to, TimeWindow timeWindow, int minElapsedTime, int maxElapsedTime) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        // TODO a fast schema destination (e.g. cache) is stored in 20ms buckets, read as 200ms for now
        ElapsedTimeBucketInfo bucketInfo = createElapsedTimeBucketInfo(minElapsedTime, maxElapsedTime, MIN_INTERVAL_FOR_ELAPSED_TIME);
        if (bucketInfo.bucketList().size() < MIN_BUCKET_COUNT) {
            throw new IllegalArgumentException("elapsed time range is too small. min:" + minElapsedTime + " max:" + maxElapsedTime);
        }

        final List<HeatmapResultCell> resultCells = selectLinkData(from, to, timeWindow, bucketInfo);
        List<HeatmapCell> successData = filterByResult(resultCells, RESULT_SUCCESS);
        List<HeatmapCell> failData = filterByResult(resultCells, RESULT_FAIL);
        return createHeatmapData(timeWindow, successData, failData, bucketInfo);
    }

    private List<HeatmapResultCell> selectLinkData(Application from, Application to, TimeWindow timeWindow, ElapsedTimeBucketInfo bucketInfo) {
        if (from.getServiceType().isUser()) {
            return selectUserLinkData(to, timeWindow, bucketInfo);
        }
        final List<LinkKey> unfilteredLinks = linkResolver.findUnfilteredLinks(from, to, timeWindow);
        if (unfilteredLinks.isEmpty()) {
            logger.debug("link not found. from:{} to:{}", from, to);
            return List.of();
        }
        // same order as the link histogram : out link first, in link of the WAS only if it is empty
        final List<HeatmapResultCell> outLinkData = selectOutLinkData(unfilteredLinks, timeWindow, bucketInfo);
        if (!outLinkData.isEmpty() || !inLinkEnabled || !to.getServiceType().isWas()) {
            return outLinkData;
        }
        // getCounter() does not include this call yet
        inLinkFallbackLogger.info("in link table is read, the link table has no row. total:{} from:{} to:{}",
                inLinkFallbackLogger.getCounter() + 1, from, to);
        return selectInLinkData(unfilteredLinks, timeWindow, bucketInfo);
    }

    // one query for each stored link
    private List<HeatmapResultCell> selectOutLinkData(List<LinkKey> unfilteredLinks, TimeWindow timeWindow, ElapsedTimeBucketInfo bucketInfo) {
        final List<List<HeatmapResultCell>> results = new ArrayList<>();
        for (HeatmapStoredLink link : linkResolver.findStoredLinks(unfilteredLinks, timeWindow.getWindowRange())) {
            if (linkResolver.isRpcDestination(link)) {
                HeatmapLinkTypeRangeSearchKey searchKey = new HeatmapLinkTypeRangeSearchKey(linkTableName,
                        link.serviceName(), link.applicationName(), link.applicationServiceType(),
                        link.destinations(), ServiceTypeCategory.RPC.getMinCode(), ServiceTypeCategory.RPC.getMaxCode(),
                        timeWindow, bucketInfo);
                results.add(heatmapChartDao.getHeatmapLinkDataByTypeRange(searchKey));
            } else {
                HeatmapLinkSearchKey searchKey = new HeatmapLinkSearchKey(linkTableName,
                        link.serviceName(), link.applicationName(), link.applicationServiceType(),
                        link.destinations(), link.destinationServiceType(),
                        timeWindow, bucketInfo);
                results.add(heatmapChartDao.getHeatmapLinkData(searchKey));
            }
        }
        return mergeCells(results);
    }

    // one query for the requested link. several queries only if a ServerMapDataFilter draws several links as one.
    // e.g. wasA drawn as one node for wasA(TOMCAT) and wasA(SPRING_BOOT) -> wasB : 2 queries, merged
    // the time is that of the span of the WAS, the link table has the time measured by the caller
    private List<HeatmapResultCell> selectInLinkData(List<LinkKey> unfilteredLinks, TimeWindow timeWindow, ElapsedTimeBucketInfo bucketInfo) {
        final List<List<HeatmapResultCell>> results = new ArrayList<>();
        for (LinkKey link : new LinkedHashSet<>(unfilteredLinks)) {
            final Application from = link.getFrom();
            final Application to = link.getTo();
            HeatmapInLinkSearchKey searchKey = new HeatmapInLinkSearchKey(inLinkTableName,
                    to.getService().getServiceName(), to.getApplicationName(), (int) to.getServiceType().getCode(),
                    from.getService().getServiceUid(), from.getApplicationName(), (int) from.getServiceType().getCode(),
                    timeWindow, bucketInfo);
            results.add(heatmapChartDao.getHeatmapInLinkData(searchKey));
        }
        return mergeCells(results);
    }

    // USER has no agent, USER -> WAS is recorded only by the span of the WAS.
    // hbase : in link of the WAS. pinot : out link of USER in the link table, in link of the WAS in the in link table
    // the link table has no USER row if the collector does not store it (kafka.heatmap.link.user.enabled)
    private List<HeatmapResultCell> selectUserLinkData(Application to, TimeWindow timeWindow, ElapsedTimeBucketInfo bucketInfo) {
        // the link table is read unless the in link is enabled
        if (inLinkEnabled) {
            HeatmapInLinkSearchKey searchKey = new HeatmapInLinkSearchKey(inLinkTableName,
                    to.getService().getServiceName(), to.getApplicationName(), (int) to.getServiceType().getCode(),
                    to.getService().getServiceUid(), to.getApplicationName(), (int) ServiceType.USER.getCode(),
                    timeWindow, bucketInfo);
            return heatmapChartDao.getHeatmapInLinkData(searchKey);
        }
        // USER is stored with the service and the name of the WAS. e.g. USER -> appA : appA(USER) -> appA(TOMCAT)
        HeatmapLinkSearchKey searchKey = new HeatmapLinkSearchKey(linkTableName,
                to.getService().getServiceName(), to.getApplicationName(), (int) ServiceType.USER.getCode(),
                List.of(to.getApplicationName()), (int) to.getServiceType().getCode(),
                timeWindow, bucketInfo);
        return heatmapChartDao.getHeatmapLinkData(searchKey);
    }

    // the same cell of several queries is summed here, the heatmap builder overwrites a cell given twice
    private List<HeatmapResultCell> mergeCells(List<List<HeatmapResultCell>> results) {
        if (results.isEmpty()) {
            return List.of();
        }
        if (results.size() == 1) {
            return results.get(0);
        }
        final Map<HeatmapResultCell, Integer> countMap = new LinkedHashMap<>();
        for (List<HeatmapResultCell> cells : results) {
            for (HeatmapResultCell cell : cells) {
                final HeatmapResultCell key = new HeatmapResultCell(cell.timestamp(), cell.elapsedTime(), 0, cell.result());
                countMap.merge(key, cell.count(), Integer::sum);
            }
        }
        final List<HeatmapResultCell> merged = new ArrayList<>(countMap.size());
        for (Map.Entry<HeatmapResultCell, Integer> entry : countMap.entrySet()) {
            final HeatmapResultCell key = entry.getKey();
            merged.add(new HeatmapResultCell(key.timestamp(), key.elapsedTime(), entry.getValue(), key.result()));
        }
        return merged;
    }

    private List<HeatmapCell> filterByResult(List<HeatmapResultCell> resultCells, String result) {
        List<HeatmapCell> cells = new ArrayList<>(resultCells.size());
        for (HeatmapResultCell resultCell : resultCells) {
            if (result.equals(resultCell.result())) {
                cells.add(resultCell.toHeatmapCell());
            }
        }
        return cells;
    }

    private HeatMapData createHeatmapData(TimeWindow timeWindow, List<HeatmapCell> successHeatmapAppData, List<HeatmapCell> failHeatmapAppData, ElapsedTimeBucketInfo elapsedTimeBucketInfo) {
        TimeSeriesBuilder timeSeriesBuilder = new TimeSeriesBuilder(successHeatmapAppData, failHeatmapAppData, timeWindow, elapsedTimeBucketInfo.bucketList());
        return timeSeriesBuilder.createHeatMapData();
    }

    protected ElapsedTimeBucketInfo createElapsedTimeBucketInfo(int minElapsedTime, int maxElapsedTime) {
        return createElapsedTimeBucketInfo(minElapsedTime, maxElapsedTime, MIN_INTERVAL_FOR_ELAPSED_TIME);
    }

    protected ElapsedTimeBucketInfo createElapsedTimeBucketInfo(int minElapsedTime, int maxElapsedTime, int minInterval) {
        int timeInterval = calculateTimeInterval(minElapsedTime, maxElapsedTime, minInterval);

        List<Integer> bucketList = new ArrayList<Integer>();

        int value;
        if (minElapsedTime == 0) {
            value = timeInterval;
        } else {
            value = minElapsedTime;
        }

        while (value < maxElapsedTime) {
            bucketList.add(value);
            value += timeInterval;
        }

        bucketList.add(maxElapsedTime);

        return new ElapsedTimeBucketInfo(bucketList, timeInterval);
    }

    protected int calculateTimeInterval(int minElapsedTime, int maxElapsedTime) {
        return calculateTimeInterval(minElapsedTime, maxElapsedTime, MIN_INTERVAL_FOR_ELAPSED_TIME);
    }

    protected int calculateTimeInterval(int minElapsedTime, int maxElapsedTime, int minInterval) {
        int range = maxElapsedTime - minElapsedTime;
        if (range <= (YAXIS_CELL_MAXCOUNT * minInterval)) {
            return minInterval;
        }

        if (minElapsedTime == 0) {
            return range / (YAXIS_CELL_MAXCOUNT);
        } else {
            return range / (YAXIS_CELL_MAXCOUNT - 1);
        }
    }
}
