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

public record HeatmapOutLinkRecord(String serviceName,
                                String applicationName,
                                String destination,
                                long eventTime,
                                int elapsedTime,
                                String result,
                                int applicationServiceType,
                                int destinationServiceType,
                                long count) {

    public static final String RESULT_SUCCESS = "suc";
    public static final String RESULT_FAILURE = "fal";

    public static HeatmapOutLinkRecord of(HeatmapOutLinkKey key, long count) {
        String result = key.success() ? RESULT_SUCCESS : RESULT_FAILURE;
        return new HeatmapOutLinkRecord(key.serviceName(), key.applicationName(), key.destination(),
                key.eventTime(), key.elapsedTime(), result,
                key.applicationServiceType(), key.destinationServiceType(), count);
    }
}
