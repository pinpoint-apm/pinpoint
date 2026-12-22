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

import com.navercorp.pinpoint.common.server.applicationmap.Vertex;

import java.util.Objects;

/**
 * Callee side link: application <- caller application.
 */
public record HeatmapInLinkKey(String serviceName,
                               String applicationName,
                               int callerServiceUid,
                               String callerApplicationName,
                               long eventTime,
                               int elapsedTime,
                               boolean success,
                               int applicationServiceType,
                               int callerServiceType) {

    public HeatmapInLinkKey {
        Objects.requireNonNull(serviceName, "serviceName");
        Objects.requireNonNull(applicationName, "applicationName");
        Objects.requireNonNull(callerApplicationName, "callerApplicationName");
    }

    public static HeatmapInLinkKey of(String serviceName, long eventTime, Vertex application, Vertex caller,
                                      int elapsed, boolean error) {
        final int interval = HeatmapOutLinkKey.elapsedTimeInterval(application.serviceType().getHistogramSchema());
        return new HeatmapInLinkKey(serviceName, application.applicationName(),
                caller.serviceUid(), caller.applicationName(),
                eventTime, HeatmapOutLinkKey.roundUpElapsedTime(elapsed, interval), !error,
                application.serviceType().getCode(), caller.serviceType().getCode());
    }
}
