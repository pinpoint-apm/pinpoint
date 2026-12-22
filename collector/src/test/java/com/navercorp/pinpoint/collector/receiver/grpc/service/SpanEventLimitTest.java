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

package com.navercorp.pinpoint.collector.receiver.grpc.service;

import com.navercorp.pinpoint.grpc.trace.PSpan;
import com.navercorp.pinpoint.grpc.trace.PSpanChunk;
import com.navercorp.pinpoint.grpc.trace.PSpanEvent;
import com.navercorp.pinpoint.grpc.trace.PSpanMessage;
import com.navercorp.pinpoint.grpc.trace.PSpanMessageBatch;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpanEventLimitTest {

    private final SpanEventLimit limit = new SpanEventLimit(10, 25);

    @Test
    void message_span_withinAndOverPerSpanLimit() {
        assertThat(limit.accept(span(10))).isTrue();
        assertThat(limit.accept(span(11))).isFalse();
    }

    @Test
    void message_spanChunk_withinAndOverPerSpanLimit() {
        assertThat(limit.accept(spanChunk(10))).isTrue();
        assertThat(limit.accept(spanChunk(11))).isFalse();
    }

    @Test
    void message_empty_isAccepted() {
        assertThat(limit.accept(PSpanMessage.getDefaultInstance())).isTrue();
        assertThat(SpanEventLimit.spanEventCount(PSpanMessage.getDefaultInstance())).isZero();
    }

    @Test
    void batch_withinBothLimits() {
        PSpanMessageBatch batch = batch(span(10), spanChunk(10), span(5));
        assertThat(limit.accept(batch)).isTrue();
        assertThat(SpanEventLimit.spanEventCount(batch)).isEqualTo(25);
    }

    @Test
    void batch_oneSpanOverPerSpanLimit() {
        assertThat(limit.accept(batch(span(1), spanChunk(11)))).isFalse();
    }

    @Test
    void batch_totalOverPerBatchLimit() {
        // every span is within the per-span limit, the sum is not
        assertThat(limit.accept(batch(span(10), span(10), span(6)))).isFalse();
    }

    @Test
    void batch_empty_isAccepted() {
        assertThat(limit.accept(PSpanMessageBatch.getDefaultInstance())).isTrue();
    }

    @Test
    void invalidLimits() {
        assertThatThrownBy(() -> new SpanEventLimit(0, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpanEventLimit(10, 9)).isInstanceOf(IllegalArgumentException.class);
    }

    static PSpanMessage span(int spanEvents) {
        PSpan.Builder span = PSpan.newBuilder();
        for (int i = 0; i < spanEvents; i++) {
            span.addSpanEvent(PSpanEvent.getDefaultInstance());
        }
        return PSpanMessage.newBuilder().setSpan(span).build();
    }

    static PSpanMessage spanChunk(int spanEvents) {
        PSpanChunk.Builder spanChunk = PSpanChunk.newBuilder();
        for (int i = 0; i < spanEvents; i++) {
            spanChunk.addSpanEvent(PSpanEvent.getDefaultInstance());
        }
        return PSpanMessage.newBuilder().setSpanChunk(spanChunk).build();
    }

    static PSpanMessageBatch batch(PSpanMessage... messages) {
        PSpanMessageBatch.Builder batch = PSpanMessageBatch.newBuilder();
        for (PSpanMessage message : messages) {
            batch.addSpan(message);
        }
        return batch.build();
    }
}
