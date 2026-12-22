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

package com.navercorp.pinpoint.web.heatmap.vo;

import com.navercorp.pinpoint.common.server.util.StringPrecondition;
import com.navercorp.pinpoint.common.timeseries.time.Range;
import com.navercorp.pinpoint.common.timeseries.window.TimePrecision;
import com.navercorp.pinpoint.common.timeseries.window.TimeWindow;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * A -> B, searched from A. B is searched by a range of service types, such as a ServiceTypeCategory.
 */
public class HeatmapLinkTypeRangeSearchKey {

    private static final int RESULT_COUNT = 2;

    private final String tableName;

    // A : caller
    private final String serviceName;
    private final String applicationName;
    // null : every service type
    private final Integer applicationServiceType;

    // B : destination
    private final List<String> destinations;
    // inclusive
    private final int minDestinationServiceType;
    private final int maxDestinationServiceType;

    private final Range range;
    private final TimePrecision timePrecision;
    private final long limit;
    private final int maxYAsix;
    private final int minYAsix;
    private final int elapsedTimeInterval;
    private final int largestMultiple;

    public HeatmapLinkTypeRangeSearchKey(String tableName,
                                         String serviceName, String applicationName, @Nullable Integer applicationServiceType,
                                         List<String> destinations, int minDestinationServiceType, int maxDestinationServiceType,
                                         TimeWindow timeWindow, ElapsedTimeBucketInfo bucketInfo) {
        this.tableName = StringPrecondition.requireHasLength(tableName, "tableName");

        this.serviceName = StringPrecondition.requireHasLength(serviceName, "serviceName");
        this.applicationName = StringPrecondition.requireHasLength(applicationName, "applicationName");
        this.applicationServiceType = applicationServiceType;

        this.destinations = Objects.requireNonNull(destinations, "destinations");
        if (destinations.isEmpty()) {
            throw new IllegalArgumentException("destinations must not be empty");
        }
        this.minDestinationServiceType = minDestinationServiceType;
        this.maxDestinationServiceType = maxDestinationServiceType;

        Objects.requireNonNull(timeWindow, "timeWindow");
        Objects.requireNonNull(bucketInfo, "bucketInfo");
        this.range = timeWindow.getWindowRange();
        this.timePrecision = TimePrecision.newTimePrecision(TimeUnit.MILLISECONDS, timeWindow.getWindowSlotSize());
        this.limit = (long) timeWindow.getWindowRangeCount() * bucketInfo.bucketList().size() * RESULT_COUNT;
        this.elapsedTimeInterval = bucketInfo.timeInterval();
        this.minYAsix = bucketInfo.min();
        this.maxYAsix = bucketInfo.max();
        this.largestMultiple = bucketInfo.findLargestMultipleBelow();
    }

    public String getTableName() {
        return tableName;
    }

    public String getServiceName() {
        return serviceName;
    }

    public String getApplicationName() {
        return applicationName;
    }

    public Integer getApplicationServiceType() {
        return applicationServiceType;
    }

    public List<String> getDestinations() {
        return destinations;
    }

    public int getMinDestinationServiceType() {
        return minDestinationServiceType;
    }

    public int getMaxDestinationServiceType() {
        return maxDestinationServiceType;
    }

    public Range getRange() {
        return range;
    }

    public TimePrecision getTimePrecision() {
        return timePrecision;
    }

    public long getLimit() {
        return limit;
    }

    public int getMaxYAsix() {
        return maxYAsix;
    }

    public int getMinYAsix() {
        return minYAsix;
    }

    public int getElapsedTimeInterval() {
        return elapsedTimeInterval;
    }

    public int getLargestMultiple() {
        return largestMultiple;
    }

    @Override
    public String toString() {
        return "HeatmapLinkTypeRangeSearchKey{" +
                "tableName='" + tableName + '\'' +
                ", serviceName='" + serviceName + '\'' +
                ", applicationName='" + applicationName + '\'' +
                ", applicationServiceType=" + applicationServiceType +
                ", destinations=" + destinations +
                ", destinationServiceType=" + minDestinationServiceType + "~" + maxDestinationServiceType +
                ", range=" + range +
                ", limit=" + limit +
                '}';
    }
}
