package com.navercorp.pinpoint.collector.heatmap.config;

import com.navercorp.pinpoint.collector.heatmap.dao.HeatmapDao;
import com.navercorp.pinpoint.collector.heatmap.vo.HeatmapStatKey;
import com.navercorp.pinpoint.collector.heatmap.service.LinkHeatmapService;
import com.navercorp.pinpoint.loader.service.ServiceTypeRegistryService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class HeatmapSchedulerConfigurationTest {

    @Mock
    private HeatmapDao heatmapDao;

    private final HeatmapStatKey key = new HeatmapStatKey("svc", "app", "agent", 10_000, 200, true);

    @Test
    void fanOutSendsToEachEnabledLevel() {
        doReturn(CompletableFuture.completedFuture(null)).when(heatmapDao).insert(any(), anyLong());
        doReturn(CompletableFuture.completedFuture(null)).when(heatmapDao).insertAgentStat(any(), anyLong());
        HeatmapSchedulerConfiguration.fanOut(heatmapDao, true, true).apply(key, 3L);
        verify(heatmapDao).insert(key, 3L);
        verify(heatmapDao).insertAgentStat(key, 3L);
    }

    @Test
    void fanOutSkipsDisabledLevel() {
        HeatmapSchedulerConfiguration.fanOut(heatmapDao, false, true).apply(key, 3L);
        verify(heatmapDao, never()).insert(key, 3L);
        verify(heatmapDao).insertAgentStat(key, 3L);
    }

    private ApplicationContextRunner newContextRunner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(HeatmapSchedulerConfiguration.class, HeatmapProperties.class)
                .withPropertyValues(
                        "kafka.heatmap.topic.prefix=heatmap-stat-app-",
                        "kafka.heatmap.topic.padding.length=2",
                        "kafka.heatmap.topic.count=1",
                        "kafka.heatmap.key.partition.count=1")
                .withBean(HeatmapDao.class, () -> heatmapDao)
                .withBean(ServiceTypeRegistryService.class, () -> mock(ServiceTypeRegistryService.class));
    }

    @Test
    void linkBeansAreCreatedWhenEnabled() {
        newContextRunner()
                .withPropertyValues("kafka.heatmap.link.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(LinkHeatmapService.class);
                    assertThat(context).hasBean("heatmapOutLinkFlusher");
                });
    }

    @Test
    void linkIntervalBelowMinimumIsRaised() {
        newContextRunner()
                .withPropertyValues("kafka.heatmap.link.enabled=true", "kafka.heatmap.link.aggregation.interval-ms=0")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean("heatmapOutLinkFlusher");
                    HeatmapProperties heatmapProperties = context.getBean(HeatmapProperties.class);
                    assertThat(heatmapProperties.getOutLinkAggregationInterval()).isEqualTo(Duration.ofMillis(1000));
                });
    }

    @Test
    void linkBeansAreNotCreatedByDefault() {
        newContextRunner()
                .run(context -> {
                    assertThat(context).doesNotHaveBean(LinkHeatmapService.class);
                    assertThat(context).doesNotHaveBean("heatmapOutLinkFlusher");
                });
    }

    @Test
    void inLinkBeansAreCreatedWhenEnabled() {
        newContextRunner()
                .withPropertyValues("kafka.heatmap.in-link.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(LinkHeatmapService.class);
                    assertThat(context).hasBean("heatmapInLinkFlusher");
                    assertThat(context).doesNotHaveBean("heatmapOutLinkFlusher");
                });
    }

    @Test
    void inLinkBeansAreNotCreatedByDefault() {
        newContextRunner()
                .run(context -> {
                    assertThat(context).doesNotHaveBean("heatmapInLinkFlusher");
                });
    }
}
