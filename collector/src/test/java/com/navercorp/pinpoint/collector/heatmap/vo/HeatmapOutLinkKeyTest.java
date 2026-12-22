package com.navercorp.pinpoint.collector.heatmap.vo;

import com.navercorp.pinpoint.common.trace.HistogramSchemas;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HeatmapOutLinkKeyTest {

    @Test
    void intervalFollowsHistogramSchema() {
        assertThat(HeatmapOutLinkKey.elapsedTimeInterval(HistogramSchemas.NORMAL_SCHEMA)).isEqualTo(200);
        assertThat(HeatmapOutLinkKey.elapsedTimeInterval(HistogramSchemas.FAST_SCHEMA)).isEqualTo(20);
    }

    @Test
    void roundUpElapsedTime() {
        // 0ms falls into the first bucket, same as the application heatmap
        assertThat(HeatmapOutLinkKey.roundUpElapsedTime(0, 20)).isEqualTo(20);
        assertThat(HeatmapOutLinkKey.roundUpElapsedTime(1, 20)).isEqualTo(20);
        assertThat(HeatmapOutLinkKey.roundUpElapsedTime(20, 20)).isEqualTo(20);
        assertThat(HeatmapOutLinkKey.roundUpElapsedTime(21, 20)).isEqualTo(40);
        assertThat(HeatmapOutLinkKey.roundUpElapsedTime(201, 200)).isEqualTo(400);
    }

    @Test
    void recordKeepsRawDestination() {
        HeatmapOutLinkKey key = new HeatmapOutLinkKey("svc", "app", "db1", 10_000, 200, false, 1000, 2101);

        HeatmapOutLinkRecord record = HeatmapOutLinkRecord.of(key, 3L);

        assertThat(record.destination()).isEqualTo("db1");
        assertThat(record.result()).isEqualTo(HeatmapOutLinkRecord.RESULT_FAILURE);
        assertThat(record.count()).isEqualTo(3L);
    }
}
