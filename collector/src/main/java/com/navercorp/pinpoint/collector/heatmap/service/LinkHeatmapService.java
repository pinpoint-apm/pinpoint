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
package com.navercorp.pinpoint.collector.heatmap.service;

import com.navercorp.pinpoint.collector.applicationmap.model.ApplicationMapModel;
import com.navercorp.pinpoint.collector.applicationmap.model.InLinkRow;
import com.navercorp.pinpoint.collector.applicationmap.model.OutLinkRow;
import com.navercorp.pinpoint.collector.applicationmap.service.ApplicationMapModelListener;
import com.navercorp.pinpoint.collector.heatmap.counter.HeatmapCounter;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapInLinkKey;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapOutLinkKey;
import com.navercorp.pinpoint.common.server.applicationmap.Vertex;
import com.navercorp.pinpoint.common.timeseries.window.DefaultTimeSlot;
import com.navercorp.pinpoint.common.timeseries.window.TimeSlot;
import org.jspecify.annotations.Nullable;

/**
 * Counts the links of the application map.
 * out link: caller -> destination, including USER -> application. in link: application <- caller application.
 */
public class LinkHeatmapService implements ApplicationMapModelListener {

    // matches roundedEventTime granularity of the pinot heatmap tables
    private static final long TIME_SLOT_RESOLUTION = 10_000L;

    // null when the link is disabled
    private final @Nullable HeatmapCounter<HeatmapOutLinkKey> outLinkCounter;
    private final boolean userLinkEnabled;
    private final @Nullable HeatmapCounter<HeatmapInLinkKey> inLinkCounter;
    private final TimeSlot timeSlot = new DefaultTimeSlot(TIME_SLOT_RESOLUTION);

    public LinkHeatmapService(@Nullable HeatmapCounter<HeatmapOutLinkKey> outLinkCounter, boolean userLinkEnabled,
                              @Nullable HeatmapCounter<HeatmapInLinkKey> inLinkCounter) {
        this.outLinkCounter = outLinkCounter;
        this.userLinkEnabled = userLinkEnabled;
        this.inLinkCounter = inLinkCounter;
    }

    @Override
    public void onModel(String serviceName, ApplicationMapModel model) {
        if (serviceName == null) {
            return;
        }
        final long eventTime = timeSlot.getTimeSlot(model.getRequestTime());
        if (outLinkCounter != null) {
            for (OutLinkRow row : model.getOutLinks()) {
                if (row.elapsed() < 0) {
                    continue;
                }
                final Vertex destination = row.outVertex();
                outLinkCounter.increment(HeatmapOutLinkKey.of(serviceName, eventTime, row.selfVertex(),
                        destination.applicationName(), destination.serviceType(), row.elapsed(), row.error()));
            }
            if (userLinkEnabled) {
                for (InLinkRow row : model.getInLinks()) {
                    // USER has no span, USER -> application exists only as the in link of the application
                    final Vertex user = row.selfVertex();
                    if (row.elapsed() < 0 || !user.serviceType().isUser()) {
                        continue;
                    }
                    final Vertex application = row.inVertex();
                    outLinkCounter.increment(HeatmapOutLinkKey.of(serviceName, eventTime, user,
                            application.applicationName(), application.serviceType(), row.elapsed(), row.error()));
                }
            }
        }
        if (inLinkCounter != null) {
            for (InLinkRow row : model.getInLinks()) {
                // the in link of a span event is the mirror of an out link
                if (row.elapsed() < 0 || !row.inVertex().serviceType().isWas()) {
                    continue;
                }
                inLinkCounter.increment(HeatmapInLinkKey.of(serviceName, eventTime, row.inVertex(),
                        row.selfVertex(), row.elapsed(), row.error()));
            }
        }
    }
}
