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

public record HeatmapInLinkRecord(String serviceName,
                                  String applicationName,
                                  int callerServiceUid,
                                  String callerApplicationName,
                                  long eventTime,
                                  int elapsedTime,
                                  String result,
                                  int applicationServiceType,
                                  int callerServiceType,
                                  long count) {

    public static HeatmapInLinkRecord of(HeatmapInLinkKey key, long count) {
        String result = key.success() ? HeatmapOutLinkRecord.RESULT_SUCCESS : HeatmapOutLinkRecord.RESULT_FAILURE;
        return new HeatmapInLinkRecord(key.serviceName(), key.applicationName(),
                key.callerServiceUid(), key.callerApplicationName(),
                key.eventTime(), key.elapsedTime(), result,
                key.applicationServiceType(), key.callerServiceType(), count);
    }
}
