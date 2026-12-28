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

import java.util.Objects;

/**
 * Counts the links of the application map.
 * out link: caller -> destination, including USER -> application. in link: application <- caller application.
 */
public class LinkHeatmapService implements ApplicationMapModelListener {

    // matches roundedEventTime granularity of the pinot heatmap tables
    private static final long TIME_SLOT_RESOLUTION = 10_000L;

    private final HeatmapCounter<HeatmapOutLinkKey> outLinkCounter;
    private final HeatmapCounter<HeatmapInLinkKey> inLinkCounter;
    // queue -> WAS is also stored in the link table
    private final boolean queueLinkEnabled;
    private final TimeSlot timeSlot = new DefaultTimeSlot(TIME_SLOT_RESOLUTION);

    public LinkHeatmapService(HeatmapCounter<HeatmapOutLinkKey> outLinkCounter, HeatmapCounter<HeatmapInLinkKey> inLinkCounter,
                              boolean queueLinkEnabled) {
        this.outLinkCounter = Objects.requireNonNull(outLinkCounter, "outLinkCounter");
        this.inLinkCounter = Objects.requireNonNull(inLinkCounter, "inLinkCounter");
        this.queueLinkEnabled = queueLinkEnabled;
    }

    @Override
    public void onModel(String serviceName, ApplicationMapModel model) {
        if (serviceName == null) {
            return;
        }
        final long eventTime = timeSlot.getTimeSlot(model.getRequestTime());
        for (OutLinkRow row : model.getOutLinks()) {
            if (row.elapsed() < 0) {
                continue;
            }
            // queue -> WAS : the in link table has the same row
            if (!queueLinkEnabled && row.selfVertex().serviceType().isQueue() && row.outVertex().serviceType().isWas()) {
                continue;
            }
            final Vertex destination = row.outVertex();
            outLinkCounter.increment(HeatmapOutLinkKey.of(serviceName, eventTime, row.selfVertex(),
                    destination.applicationName(), destination.serviceType(), row.elapsed(), row.error()));
        }
        for (InLinkRow row : model.getInLinks()) {
            if (row.elapsed() < 0) {
                continue;
            }
            final Vertex caller = row.selfVertex();
            final Vertex application = row.inVertex();
            // the in link of a span event is the mirror of an out link
            if (application.serviceType().isWas()) {
                inLinkCounter.increment(HeatmapInLinkKey.of(serviceName, eventTime, application,
                        caller, row.elapsed(), row.error()));
            }
        }
    }
}
