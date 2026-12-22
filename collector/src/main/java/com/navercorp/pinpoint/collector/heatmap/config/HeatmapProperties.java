/*
 * Copyright 2025 NAVER Corp.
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

package com.navercorp.pinpoint.collector.heatmap.config;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * @author minwoo-jung
 */
@Component
public class HeatmapProperties {

    static final long MIN_LINK_AGGREGATION_INTERVAL_MILLIS = 1000;

    private final Logger logger = LogManager.getLogger(this.getClass());

    @Value("${kafka.heatmap.app.enabled:true}")
    private boolean appEnabled;
    @Value("${kafka.heatmap.topic.prefix}")
    private String heatmapTopicPrefix;
    @Value("${kafka.heatmap.topic.padding.length}")
    private int heatMapTopicPaddingLength;
    @Value("${kafka.heatmap.topic.count}")
    private int heatmapTopicCount;
    @Value("${kafka.heatmap.key.partition.count}")
    private int heatmapKeyPartitionCount;
    // 0 disables aggregation and sends per span
    @Value("${kafka.heatmap.aggregation.interval-ms:0}")
    private long aggregationIntervalMillis;
    @Value("${kafka.heatmap.aggregation.flush-timeout-ms:60000}")
    private long flushTimeoutMillis;

    @Value("${kafka.heatmap.agent.enabled:false}")
    private boolean agentEnabled;
    @Value("${kafka.heatmap.agent.topic:heatmap-stat}")
    private String agentTopic;

    @Value("${kafka.heatmap.link.enabled:false}")
    private boolean outLinkEnabled;

    @Value("${kafka.heatmap.link.topic:heatmap-stat-link}")
    private String outLinkTopic;

    @Value("${kafka.heatmap.link.aggregation.interval-ms:10000}")
    private long outLinkAggregationIntervalMillis;

    // USER -> application is stored as the out link of USER
    @Value("${kafka.heatmap.link.user.enabled:true}")
    private boolean userLinkEnabled;

    @Value("${kafka.heatmap.in-link.enabled:false}")
    private boolean inLinkEnabled;

    @Value("${kafka.heatmap.in-link.topic:heatmap-stat-in-link}")
    private String inLinkTopic;

    @Value("${kafka.heatmap.in-link.aggregation.interval-ms:10000}")
    private long inLinkAggregationIntervalMillis;

    public boolean isOutLinkEnabled() {
        return outLinkEnabled;
    }

    public String getOutLinkTopic() {
        return outLinkTopic;
    }

    public Duration getOutLinkAggregationInterval() {
        return linkAggregationInterval("kafka.heatmap.link.aggregation.interval-ms", outLinkAggregationIntervalMillis);
    }

    public boolean isUserLinkEnabled() {
        return userLinkEnabled;
    }

    public boolean isInLinkEnabled() {
        return inLinkEnabled;
    }

    public String getInLinkTopic() {
        return inLinkTopic;
    }

    public Duration getInLinkAggregationInterval() {
        return linkAggregationInterval("kafka.heatmap.in-link.aggregation.interval-ms", inLinkAggregationIntervalMillis);
    }

    private Duration linkAggregationInterval(String name, long intervalMillis) {
        if (intervalMillis < MIN_LINK_AGGREGATION_INTERVAL_MILLIS) {
            logger.warn("{}:{} is too small. use {}", name, intervalMillis, MIN_LINK_AGGREGATION_INTERVAL_MILLIS);
            return Duration.ofMillis(MIN_LINK_AGGREGATION_INTERVAL_MILLIS);
        }
        return Duration.ofMillis(intervalMillis);
    }

    public boolean isAppEnabled() {
        return appEnabled;
    }

    public boolean isAgentEnabled() {
        return agentEnabled;
    }

    public String getAgentTopic() {
        return agentTopic;
    }

    public String getHeatmapTopicPrefix() {
        return heatmapTopicPrefix;
    }

    public int getHeatMapTopicPaddingLength() {
        return heatMapTopicPaddingLength;
    }

    public int getHeatmapTopicCount() {
        return heatmapTopicCount;
    }

    public int getHeatmapKeyPartitionCount() {
        return heatmapKeyPartitionCount;
    }

    public Duration getAggregationInterval() {
        return Duration.ofMillis(aggregationIntervalMillis);
    }

    public Duration getFlushTimeout() {
        return Duration.ofMillis(flushTimeoutMillis);
    }
}
