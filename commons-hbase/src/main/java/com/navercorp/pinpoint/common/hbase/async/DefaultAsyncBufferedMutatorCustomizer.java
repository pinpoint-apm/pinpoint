/*
 * Copyright 2023 NAVER Corp.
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
 *
 */

package com.navercorp.pinpoint.common.hbase.async;

import org.apache.hadoop.hbase.client.AsyncBufferedMutatorBuilder;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

public class DefaultAsyncBufferedMutatorCustomizer implements AsyncBufferedMutatorCustomizer {

    // A size below this cannot hold more than a put or two, so every put would be flushed on its own.
    // It guards against a number of puts given as the size, e.g. writeBufferSize=100
    static final DataSize MIN_WRITE_BUFFER_SIZE = DataSize.ofKilobytes(1);

    // The buffer is flushed when the mutations in it reach this size (the sum of Mutation.heapSize()).
    // 128KB is about 100 puts of a span with 20 span events, so it only bounds the batch of larger puts
    private DataSize writeBufferSize = DataSize.ofKilobytes(128);
    // The buffer is flushed when it holds this number of mutations
    private int maxMutations = 100;
    // The mutations left in the buffer are flushed after this time
    private Duration writeBufferPeriodicFlush = Duration.ofMillis(100);

    public DefaultAsyncBufferedMutatorCustomizer() {
    }

    public void setWriteBufferSize(DataSize writeBufferSize) {
        Objects.requireNonNull(writeBufferSize, "writeBufferSize");
        if (writeBufferSize.compareTo(MIN_WRITE_BUFFER_SIZE) < 0) {
            throw new IllegalArgumentException("writeBufferSize is the size of the buffered mutations in bytes and must be at least "
                    + MIN_WRITE_BUFFER_SIZE + ". writeBufferSize:" + writeBufferSize);
        }
        this.writeBufferSize = writeBufferSize;
    }

    public void setMaxMutations(int maxMutations) {
        if (maxMutations <= 0) {
            throw new IllegalArgumentException("maxMutations must be greater than 0. maxMutations:" + maxMutations);
        }
        this.maxMutations = maxMutations;
    }

    public void setWriteBufferPeriodicFlush(Duration writeBufferPeriodicFlush) {
        Objects.requireNonNull(writeBufferPeriodicFlush, "writeBufferPeriodicFlush");
        // AsyncBufferedMutator turns the periodic flush off for 0 or a negative value.
        // Then the mutations of a table that never reaches maxMutations stay in the buffer and their futures never complete
        if (writeBufferPeriodicFlush.isZero() || writeBufferPeriodicFlush.isNegative()) {
            throw new IllegalArgumentException("writeBufferPeriodicFlush must be greater than 0. writeBufferPeriodicFlush:" + writeBufferPeriodicFlush);
        }
        this.writeBufferPeriodicFlush = writeBufferPeriodicFlush;
    }

    @Override
    public void customize(AsyncBufferedMutatorBuilder builder) {
        // flushed by whichever of the size and the number of mutations is reached first
        builder.setWriteBufferSize(writeBufferSize.toBytes());
        builder.setMaxMutations(maxMutations);
        // in nanos: a duration below a millisecond would become 0 in millis, which turns the periodic flush off
        builder.setWriteBufferPeriodicFlush(writeBufferPeriodicFlush.toNanos(), TimeUnit.NANOSECONDS);
    }

    @Override
    public String toString() {
        return "DefaultAsyncBufferedMutatorCustomizer{" +
                "writeBufferSize=" + writeBufferSize +
                ", maxMutations=" + maxMutations +
                ", writeBufferPeriodicFlush=" + writeBufferPeriodicFlush +
                '}';
    }
}
