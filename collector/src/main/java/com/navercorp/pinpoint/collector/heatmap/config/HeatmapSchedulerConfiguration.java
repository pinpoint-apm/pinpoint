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

package com.navercorp.pinpoint.collector.heatmap.config;

import com.navercorp.pinpoint.collector.heatmap.counter.HeatmapCounter;
import com.navercorp.pinpoint.collector.heatmap.dao.HeatmapDao;
import com.navercorp.pinpoint.collector.heatmap.scheduler.HeatmapFlusher;
import com.navercorp.pinpoint.collector.heatmap.service.LinkHeatmapService;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapInLinkKey;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapOutLinkKey;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapStatKey;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;

@Configuration
public class HeatmapSchedulerConfiguration {

    @Bean
    @ConditionalOnExpression("${kafka.heatmap.aggregation.interval-ms:0} > 0")
    public HeatmapCounter<HeatmapStatKey> heatmapStatCounter() {
        return new HeatmapCounter<>();
    }

    @Bean
    @ConditionalOnExpression("${kafka.heatmap.aggregation.interval-ms:0} > 0")
    public TaskScheduler heatmapStatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("Pinpoint-HeatmapStat-Flusher-");
        scheduler.setDaemon(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }

    @Bean
    @ConditionalOnExpression("${kafka.heatmap.aggregation.interval-ms:0} > 0")
    public HeatmapFlusher<HeatmapStatKey> heatmapStatFlusher(HeatmapCounter<HeatmapStatKey> heatmapStatCounter,
                                                             HeatmapDao heatmapDao,
                                                             @Qualifier("heatmapStatScheduler") TaskScheduler scheduler,
                                                             HeatmapProperties heatmapProperties) {
        return new HeatmapFlusher<>(heatmapStatCounter,
                fanOut(heatmapDao, heatmapProperties.isAppEnabled(), heatmapProperties.isAgentEnabled()),
                scheduler, heatmapProperties.getAggregationInterval(), heatmapProperties.getFlushTimeout());
    }

    static BiFunction<HeatmapStatKey, Long, CompletableFuture<?>> fanOut(HeatmapDao heatmapDao, boolean appEnabled, boolean agentEnabled) {
        if (appEnabled && agentEnabled) {
            return (key, count) -> CompletableFuture.allOf(heatmapDao.insert(key, count), heatmapDao.insertAgentStat(key, count));
        }
        if (appEnabled) {
            return heatmapDao::insert;
        }
        if (agentEnabled) {
            return heatmapDao::insertAgentStat;
        }
        return (key, count) -> CompletableFuture.completedFuture(null);
    }

    @Bean
    @ConditionalOnProperty(name = "kafka.heatmap.link.enabled", havingValue = "true")
    public HeatmapCounter<HeatmapOutLinkKey> heatmapOutLinkCounter() {
        return new HeatmapCounter<>();
    }

    @Bean
    @ConditionalOnExpression("${kafka.heatmap.link.enabled:false} or ${kafka.heatmap.in-link.enabled:false}")
    public LinkHeatmapService linkHeatmapService(ObjectProvider<HeatmapCounter<HeatmapOutLinkKey>> heatmapOutLinkCounter,
                                                 ObjectProvider<HeatmapCounter<HeatmapInLinkKey>> heatmapInLinkCounter,
                                                 HeatmapProperties heatmapProperties) {
        return new LinkHeatmapService(heatmapOutLinkCounter.getIfAvailable(), heatmapProperties.isUserLinkEnabled(),
                heatmapInLinkCounter.getIfAvailable());
    }

    @Bean
    @ConditionalOnProperty(name = "kafka.heatmap.link.enabled", havingValue = "true")
    public TaskScheduler heatmapOutLinkScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("Pinpoint-HeatmapOutLink-Flusher-");
        scheduler.setDaemon(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }

    @Bean
    @ConditionalOnProperty(name = "kafka.heatmap.link.enabled", havingValue = "true")
    public HeatmapFlusher<HeatmapOutLinkKey> heatmapOutLinkFlusher(HeatmapCounter<HeatmapOutLinkKey> heatmapOutLinkCounter,
                                                             HeatmapDao heatmapDao,
                                                             @Qualifier("heatmapOutLinkScheduler") TaskScheduler scheduler,
                                                             HeatmapProperties heatmapProperties) {
        return new HeatmapFlusher<>(heatmapOutLinkCounter, heatmapDao::insertOutLinkStat,
                scheduler, heatmapProperties.getOutLinkAggregationInterval(), heatmapProperties.getFlushTimeout());
    }

    @Bean
    @ConditionalOnProperty(name = "kafka.heatmap.in-link.enabled", havingValue = "true")
    public HeatmapCounter<HeatmapInLinkKey> heatmapInLinkCounter() {
        return new HeatmapCounter<>();
    }

    @Bean
    @ConditionalOnProperty(name = "kafka.heatmap.in-link.enabled", havingValue = "true")
    public TaskScheduler heatmapInLinkScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("Pinpoint-HeatmapInLink-Flusher-");
        scheduler.setDaemon(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }

    @Bean
    @ConditionalOnProperty(name = "kafka.heatmap.in-link.enabled", havingValue = "true")
    public HeatmapFlusher<HeatmapInLinkKey> heatmapInLinkFlusher(HeatmapCounter<HeatmapInLinkKey> heatmapInLinkCounter,
                                                             HeatmapDao heatmapDao,
                                                             @Qualifier("heatmapInLinkScheduler") TaskScheduler scheduler,
                                                             HeatmapProperties heatmapProperties) {
        return new HeatmapFlusher<>(heatmapInLinkCounter, heatmapDao::insertInLinkStat,
                scheduler, heatmapProperties.getInLinkAggregationInterval(), heatmapProperties.getFlushTimeout());
    }
}
