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

package com.navercorp.pinpoint.otlp.trace.collector.service;

import io.micrometer.core.instrument.Counter;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Runs the task on the calling thread when the delegate rejects it, and counts the rejection.
 *
 * <p>Used for the HBase async-insert completion callback. With a plain bounded executor a rejected
 * {@code whenCompleteAsync} task is lost silently (the failure counter, WARN log and insert event
 * never fire), and for an already-completed future (e.g. the poller queue OVERFLOW) the rejection
 * is thrown back into {@code insertSpan}, failing the whole export batch.</p>
 */
final class CallerRunsOnRejectExecutor implements Executor {

    private final Executor delegate;
    private final Counter rejectedCounter;

    CallerRunsOnRejectExecutor(Executor delegate, Counter rejectedCounter) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.rejectedCounter = Objects.requireNonNull(rejectedCounter, "rejectedCounter");
    }

    @Override
    public void execute(Runnable task) {
        Objects.requireNonNull(task, "task");
        try {
            delegate.execute(task);
        } catch (RejectedExecutionException e) {
            rejectedCounter.increment();
            task.run();
        }
    }

    @Override
    public String toString() {
        return "CallerRunsOnRejectExecutor{" +
                "delegate=" + delegate +
                '}';
    }
}
