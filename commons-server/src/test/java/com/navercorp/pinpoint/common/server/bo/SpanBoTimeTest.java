/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.common.server.bo;

import com.navercorp.pinpoint.io.SpanVersion;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpanBoTimeTest {

    @Test
    void spanVersionIsFixedAtCreation() {
        assertThat(new SpanBo().getVersion()).isEqualTo(SpanVersion.TRACE_V1);
        assertThat(newSpan(SpanVersion.TRACE_V2).getVersion()).isEqualTo(SpanVersion.TRACE_V2);
        assertThat(newSpan(SpanVersion.TRACE_V3).getVersion()).isEqualTo(SpanVersion.TRACE_V3);
    }

    @Test
    void spanVersionIsUnsignedByte() {
        // a number is checked, 0 ~ 255
        SpanBo fromNumber = new SpanBo(200, TraceSourceType.PINPOINT, new SpanOwner());
        assertThat(fromNumber.getVersion()).isEqualTo(200);
        assertThat(fromNumber.getRawVersion()).isEqualTo((byte) 200);
        assertThatThrownBy(() -> new SpanBo(256, TraceSourceType.PINPOINT, new SpanOwner()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpanBo(-1, TraceSourceType.PINPOINT, new SpanOwner()))
                .isInstanceOf(IllegalArgumentException.class);

        // the stored byte is kept as it is, so the caller does not convert it
        SpanBo fromByte = new SpanBo((byte) 200, TraceSourceType.PINPOINT, new SpanOwner());
        assertThat(fromByte.getVersion()).isEqualTo(200);
        assertThat(fromByte.getRawVersion()).isEqualTo((byte) 200);
    }

    @Test
    void spanStartTimeUsesVersionUnit() {
        SpanBo v2 = newSpan(SpanVersion.TRACE_V2);
        v2.setTraceTime(2, 0, TimeUnit.MILLISECONDS);

        assertThat(v2.getStartTimeMillis()).isEqualTo(2);
        assertThat(v2.getStartTimeNanos()).isEqualTo(TimeUnit.MILLISECONDS.toNanos(2));

        SpanBo v3 = newSpan(SpanVersion.TRACE_V3);
        v3.setTraceTime(2_500_000, 500_000, TimeUnit.NANOSECONDS);

        assertThat(v3.getStartTimeMillis()).isEqualTo(2);
        assertThat(v3.getStartTimeNanos()).isEqualTo(2_500_000);
    }

    @Test
    void spanElapsedUsesVersionUnit() {
        SpanBo v2 = newSpan(SpanVersion.TRACE_V2);
        v2.setTraceTime(2, 3, TimeUnit.MILLISECONDS);

        assertThat(v2.getElapsed()).isEqualTo(3);
        assertThat(v2.getElapsedNanos()).isEqualTo(TimeUnit.MILLISECONDS.toNanos(3));

        SpanBo v3 = newSpan(SpanVersion.TRACE_V3);
        v3.setTraceTime(2_500_000, 3_700_000, TimeUnit.NANOSECONDS);

        assertThat(v3.getElapsed()).isEqualTo(3);
        assertThat(v3.getElapsedNanos()).isEqualTo(3_700_000);
    }

    @Test
    void spanEndTimeIsStartTimePlusElapsed() {
        SpanBo v2 = newSpan(SpanVersion.TRACE_V2);
        v2.setTraceTime(2, 3, TimeUnit.MILLISECONDS);

        assertThat(v2.getEndTimeMillis()).isEqualTo(5);
        assertThat(v2.getEndTimeNanos()).isEqualTo(5_000_000);

        SpanBo v3 = newSpan(SpanVersion.TRACE_V3);
        v3.setTraceTime(2_500_000, 3_700_000, TimeUnit.NANOSECONDS);

        assertThat(v3.getEndTimeMillis()).isEqualTo(6);
        assertThat(v3.getEndTimeNanos()).isEqualTo(6_200_000);
    }

    @Test
    void spanElapsedMillisSetterUsesVersionUnit() {
        SpanBo v2 = newSpan(SpanVersion.TRACE_V2);
        v2.setTraceTime(2, 0, TimeUnit.MILLISECONDS);
        v2.setElapsed(3);

        assertThat(v2.getElapsed()).isEqualTo(3);
        assertThat(v2.getEndTimeMillis()).isEqualTo(5);

        SpanBo v3 = newSpan(SpanVersion.TRACE_V3);
        v3.setTraceTime(2_500_000, 0, TimeUnit.NANOSECONDS);
        v3.setElapsed(3);

        assertThat(v3.getElapsed()).isEqualTo(3);
        assertThat(v3.getElapsedNanos()).isEqualTo(3_000_000);
        assertThat(v3.getEndTimeNanos()).isEqualTo(5_500_000);
    }

    @Test
    void spanTraceV3RejectsNegativeElapsed() {
        SpanBo span = newSpan(SpanVersion.TRACE_V3);

        assertThatThrownBy(() -> span.setTraceTime(2_500_000, -1, TimeUnit.NANOSECONDS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("elapsed time");
    }

    @Test
    void spanTraceTimeIsConvertedToVersionUnit() {
        // millis are given to a TRACE_V3 span, which keeps nanos
        SpanBo v3 = newSpan(SpanVersion.TRACE_V3);
        v3.setTraceTime(2, 3, TimeUnit.MILLISECONDS);

        assertThat(v3.getStartTimeNanos()).isEqualTo(2_000_000);
        assertThat(v3.getElapsedNanos()).isEqualTo(3_000_000);
        assertThat(v3.getEndTimeNanos()).isEqualTo(5_000_000);

        // nanos are given to a TRACE_V2 span, which keeps millis: each of them is truncated
        SpanBo v2 = newSpan(SpanVersion.TRACE_V2);
        v2.setTraceTime(2_500_000, 3_700_000, TimeUnit.NANOSECONDS);

        assertThat(v2.getStartTimeMillis()).isEqualTo(2);
        assertThat(v2.getStartTimeNanos()).isEqualTo(2_000_000);
        assertThat(v2.getElapsed()).isEqualTo(3);
        assertThat(v2.getElapsedNanos()).isEqualTo(3_000_000);
        // 2 + 3, not the 6 of 2.5 + 3.7
        assertThat(v2.getEndTimeMillis()).isEqualTo(5);
    }

    @Test
    void spanTraceTimeRequiresUnit() {
        SpanBo span = newSpan(SpanVersion.TRACE_V2);

        assertThatThrownBy(() -> span.setTraceTime(2, 3, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("unit");
    }

    private SpanBo newSpan(int version) {
        return new SpanBo(version, TraceSourceType.PINPOINT, new SpanOwner());
    }

    @Test
    void spanChunkKeyTimeUsesVersionUnit() {
        SpanChunkBo v2 = newSpanChunk(SpanVersion.TRACE_V2);
        v2.setTraceTime(2, TimeUnit.MILLISECONDS);

        assertThat(v2.getKeyTimeMillis()).isEqualTo(2);
        assertThat(v2.getKeyTimeNanos()).isEqualTo(TimeUnit.MILLISECONDS.toNanos(2));

        SpanChunkBo v3 = newSpanChunk(SpanVersion.TRACE_V3);
        v3.setTraceTime(2_500_000, TimeUnit.NANOSECONDS);

        assertThat(v3.getKeyTimeMillis()).isEqualTo(2);
        assertThat(v3.getKeyTimeNanos()).isEqualTo(2_500_000);
    }

    @Test
    void spanChunkKeyTimeIsConvertedToVersionUnit() {
        // millis are given to a TRACE_V3 span chunk, which keeps nanos
        SpanChunkBo v3 = newSpanChunk(SpanVersion.TRACE_V3);
        v3.setTraceTime(2, TimeUnit.MILLISECONDS);

        assertThat(v3.getKeyTimeMillis()).isEqualTo(2);
        assertThat(v3.getKeyTimeNanos()).isEqualTo(2_000_000);

        // nanos are given to a TRACE_V2 span chunk, which keeps millis: it is truncated
        SpanChunkBo v2 = newSpanChunk(SpanVersion.TRACE_V2);
        v2.setTraceTime(2_500_000, TimeUnit.NANOSECONDS);

        assertThat(v2.getKeyTimeMillis()).isEqualTo(2);
        assertThat(v2.getKeyTimeNanos()).isEqualTo(2_000_000);
    }

    @Test
    void spanChunkKeyTimeRequiresUnit() {
        SpanChunkBo spanChunk = newSpanChunk(SpanVersion.TRACE_V2);

        assertThatThrownBy(() -> spanChunk.setTraceTime(2, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("unit");
    }

    @Test
    void spanChunkVersionIsFixedAtCreation() {
        assertThat(new SpanChunkBo().getVersion()).isEqualTo(SpanVersion.TRACE_V1);
        assertThat(newSpanChunk(SpanVersion.TRACE_V2).getVersion()).isEqualTo(SpanVersion.TRACE_V2);
        assertThat(newSpanChunk(SpanVersion.TRACE_V3).getVersion()).isEqualTo(SpanVersion.TRACE_V3);

        // the stored byte is kept as it is, so the caller does not convert it
        SpanChunkBo fromByte = new SpanChunkBo((byte) 200, TraceSourceType.PINPOINT, new SpanOwner());
        assertThat(fromByte.getVersion()).isEqualTo(200);
    }

    @Test
    void spanChunkKeyTimeRequiresV2OrV3() {
        SpanChunkBo v1 = newSpanChunk(SpanVersion.TRACE_V1);

        assertThatThrownBy(() -> v1.setTraceTime(2, TimeUnit.MILLISECONDS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("TRACE_V2 or TRACE_V3");
    }

    private SpanChunkBo newSpanChunk(int version) {
        return new SpanChunkBo(version, TraceSourceType.PINPOINT, new SpanOwner());
    }

    @Test
    void spanEventTimeUsesExplicitV3Nanos() {
        SpanEventBo spanEvent = new SpanEventBo();
        spanEvent.setTraceTime(SpanVersion.TRACE_V3, 2_000_001, 2_500_002, 1);

        assertThat(spanEvent.hasStartTime()).isTrue();
        assertThat(spanEvent.hasEndTime()).isTrue();
        assertThat(spanEvent.getStartTimeNanos()).isEqualTo(2_000_001);
        assertThat(spanEvent.getEndTimeNanos()).isEqualTo(2_500_002);
        assertThat(spanEvent.getStartElapsed()).isEqualTo(1);
        assertThat(spanEvent.getEndElapsed()).isZero();
    }

    @Test
    void spanEventTimeRequiresExplicitV3Timestamp() {
        SpanEventBo spanEvent = new SpanEventBo();

        assertThat(spanEvent.hasStartTime()).isFalse();
        assertThat(spanEvent.hasEndTime()).isFalse();
        assertThatThrownBy(spanEvent::getStartTimeNanos)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(spanEvent::getEndTimeNanos)
                .isInstanceOf(IllegalStateException.class);
    }
}
