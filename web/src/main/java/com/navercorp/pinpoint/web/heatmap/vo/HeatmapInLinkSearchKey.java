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

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * A -> B, searched from B.
 */
public class HeatmapInLinkSearchKey {

    private static final int RESULT_COUNT = 2;

    private final String tableName;

    // B : callee
    private final String serviceName;
    private final String applicationName;
    // null : every service type
    private final Integer applicationServiceType;

    // A : caller
    // null : every service
    private final Integer callerServiceUid;
    private final String callerApplicationName;
    // null : every service type
    private final Integer callerServiceType;

    private final Range range;
    private final TimePrecision timePrecision;
    private final long limit;
    private final int maxYAsix;
    private final int minYAsix;
    private final int elapsedTimeInterval;
    private final int largestMultiple;

    public HeatmapInLinkSearchKey(String tableName,
                                  String serviceName, String applicationName, @Nullable Integer applicationServiceType,
                                  @Nullable Integer callerServiceUid, String callerApplicationName, @Nullable Integer callerServiceType,
                                  TimeWindow timeWindow, ElapsedTimeBucketInfo bucketInfo) {
        this.tableName = StringPrecondition.requireHasLength(tableName, "tableName");

        this.serviceName = StringPrecondition.requireHasLength(serviceName, "serviceName");
        this.applicationName = StringPrecondition.requireHasLength(applicationName, "applicationName");
        this.applicationServiceType = applicationServiceType;

        this.callerServiceUid = callerServiceUid;
        this.callerApplicationName = StringPrecondition.requireHasLength(callerApplicationName, "callerApplicationName");
        this.callerServiceType = callerServiceType;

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

    public Integer getCallerServiceUid() {
        return callerServiceUid;
    }

    public String getCallerApplicationName() {
        return callerApplicationName;
    }

    public Integer getCallerServiceType() {
        return callerServiceType;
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
        return "HeatmapInLinkSearchKey{" +
                "tableName='" + tableName + '\'' +
                ", serviceName='" + serviceName + '\'' +
                ", applicationName='" + applicationName + '\'' +
                ", applicationServiceType=" + applicationServiceType +
                ", callerServiceUid=" + callerServiceUid +
                ", callerApplicationName='" + callerApplicationName + '\'' +
                ", callerServiceType=" + callerServiceType +
                ", range=" + range +
                ", limit=" + limit +
                '}';
    }
}
