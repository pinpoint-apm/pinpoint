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
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CallerRunsOnRejectExecutorTest {

    private final Counter rejected = new SimpleMeterRegistry().counter("rejected");

    @Test
    void execute_delegateAccepts_runsOnDelegate() {
        List<Runnable> submitted = new ArrayList<>();
        CallerRunsOnRejectExecutor executor = new CallerRunsOnRejectExecutor(submitted::add, rejected);
        AtomicReference<Boolean> ran = new AtomicReference<>(false);

        executor.execute(() -> ran.set(true));

        assertThat(submitted).hasSize(1);
        assertThat(ran.get()).isFalse(); // handed off, not run inline
        assertThat(rejected.count()).isZero();
    }

    @Test
    void execute_delegateRejects_runsOnCallerAndCounts() {
        CallerRunsOnRejectExecutor executor = new CallerRunsOnRejectExecutor(task -> {
            throw new RejectedExecutionException("full");
        }, rejected);
        AtomicReference<Thread> ranOn = new AtomicReference<>();

        executor.execute(() -> ranOn.set(Thread.currentThread()));

        assertThat(ranOn.get()).isSameAs(Thread.currentThread());
        assertThat(rejected.count()).isEqualTo(1);
    }
}
