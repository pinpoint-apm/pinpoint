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

package com.navercorp.pinpoint.collector.heatmap.vo;

import com.navercorp.pinpoint.common.trace.HistogramSchema;

import com.navercorp.pinpoint.common.server.applicationmap.Vertex;
import com.navercorp.pinpoint.common.trace.ServiceType;

import java.util.Objects;

public record HeatmapOutLinkKey(String serviceName,
                             String applicationName,
                             String destination,
                             long eventTime,
                             int elapsedTime,
                             boolean success,
                             int applicationServiceType,
                             int destinationServiceType) {

    public HeatmapOutLinkKey {
        Objects.requireNonNull(serviceName, "serviceName");
        Objects.requireNonNull(applicationName, "applicationName");
        Objects.requireNonNull(destination, "destination");
    }

    public static HeatmapOutLinkKey of(String serviceName, long eventTime, Vertex caller,
                                       String destination, ServiceType destinationServiceType,
                                       int elapsed, boolean error) {
        final int interval = elapsedTimeInterval(destinationServiceType.getHistogramSchema());
        return new HeatmapOutLinkKey(serviceName, caller.applicationName(), destination,
                eventTime, roundUpElapsedTime(elapsed, interval), !error,
                caller.serviceType().getCode(), destinationServiceType.getCode());
    }

    public static int elapsedTimeInterval(HistogramSchema schema) {
        Objects.requireNonNull(schema, "schema");
        return schema.getFastSlot().getSlotTime() / HistogramSchema.HEATMAP_BUCKET_PER_FAST_SLOT;
    }

    public static int roundUpElapsedTime(int elapsedTime, int interval) {
        return (((elapsedTime - 1) / interval) + 1) * interval;
    }
}
