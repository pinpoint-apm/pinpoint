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

import com.navercorp.pinpoint.grpc.trace.PSpanMessage;
import com.navercorp.pinpoint.grpc.trace.PSpanMessageBatch;

/**
 * Upper bounds on the span events of one received message. A span event may be as small as two
 * bytes on the wire, so the message size limit alone does not bound how many of them one message
 * carries; they are counted before the message is queued for a worker.
 */
public class SpanEventLimit {

    private final int maxPerSpan;
    private final int maxPerBatch;

    /**
     * @param maxPerSpan  the most span events one span or span chunk may carry
     * @param maxPerBatch the most span events all spans and span chunks of one batch may carry
     */
    public SpanEventLimit(int maxPerSpan, int maxPerBatch) {
        if (maxPerSpan < 1) {
            throw new IllegalArgumentException("maxPerSpan must be >= 1: " + maxPerSpan);
        }
        if (maxPerBatch < maxPerSpan) {
            throw new IllegalArgumentException("maxPerBatch must be >= maxPerSpan(" + maxPerSpan + "): " + maxPerBatch);
        }
        this.maxPerSpan = maxPerSpan;
        this.maxPerBatch = maxPerBatch;
    }

    /**
     * @return whether the span or span chunk of {@code message} is within the per-span limit
     */
    public boolean accept(PSpanMessage message) {
        return spanEventCount(message) <= maxPerSpan;
    }

    /**
     * @return whether every span and span chunk of {@code batch} is within the per-span limit and
     * all of them together are within the per-batch limit
     */
    public boolean accept(PSpanMessageBatch batch) {
        long total = 0;
        for (PSpanMessage message : batch.getSpanList()) {
            final int count = spanEventCount(message);
            if (count > maxPerSpan) {
                return false;
            }
            total += count;
            if (total > maxPerBatch) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return the number of span events of all spans and span chunks of {@code batch}
     */
    public static long spanEventCount(PSpanMessageBatch batch) {
        long total = 0;
        for (PSpanMessage message : batch.getSpanList()) {
            total += spanEventCount(message);
        }
        return total;
    }

    /**
     * @return the number of span events of the span or span chunk of {@code message}
     */
    public static int spanEventCount(PSpanMessage message) {
        if (message.hasSpan()) {
            return message.getSpan().getSpanEventCount();
        }
        if (message.hasSpanChunk()) {
            return message.getSpanChunk().getSpanEventCount();
        }
        return 0;
    }

    @Override
    public String toString() {
        return "SpanEventLimit{" +
                "maxPerSpan=" + maxPerSpan +
                ", maxPerBatch=" + maxPerBatch +
                '}';
    }
}
