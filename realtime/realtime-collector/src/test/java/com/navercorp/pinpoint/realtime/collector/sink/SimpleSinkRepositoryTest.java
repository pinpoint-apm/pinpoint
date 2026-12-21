/*
 * Copyright 2023 NAVER Corp.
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
package com.navercorp.pinpoint.realtime.collector.sink;

import org.junit.jupiter.api.Test;
import reactor.core.Disposable;
import reactor.core.publisher.FluxSink;
import reactor.core.publisher.Mono;
import reactor.core.publisher.MonoSink;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author youngjin.kim2
 */
public class SimpleSinkRepositoryTest {

    @Test
    public void test() {
        AtomicLong idCounter = new AtomicLong(0);
        SinkRepository<FluxSink<Integer>> sinkRepository = new SimpleSinkRepository<>(idCounter);
        int numProcessor = Runtime.getRuntime().availableProcessors();
        SinkRepositoryTest.test(sinkRepository, numProcessor, 10000);
    }

    @Test
    public void disposeHandle() {
        SinkRepository<String> first = new SimpleSinkRepository<>(new AtomicLong(0));
        SinkRepository<String> second = new SimpleSinkRepository<>(new AtomicLong(0));

        SinkHandle firstHandle = first.put("first");
        SinkHandle secondHandle = second.put("second");
        assertThat(firstHandle.id()).isEqualTo(secondHandle.id());

        firstHandle.dispose();

        assertThat(first.get(firstHandle.id())).isNull();
        assertThat(second.get(secondHandle.id())).isEqualTo("second");
    }

    @Test
    public void disposeOnSuccess() {
        SinkRepository<MonoSink<String>> repository = new SimpleSinkRepository<>(new AtomicLong(0));
        AtomicReference<SinkHandle> handleRef = new AtomicReference<>();
        Mono<String> mono = Mono.create(sink -> {
            SinkHandle handle = repository.put(sink);
            sink.onDispose(handle::dispose);
            handleRef.set(handle);
        });
        AtomicReference<String> result = new AtomicReference<>();
        mono.subscribe(result::set);

        long id = handleRef.get().id();
        MonoSink<String> sink = repository.get(id);
        assertThat(sink).isNotNull();

        sink.success("response");

        assertThat(result.get()).isEqualTo("response");
        assertThat(repository.get(id)).isNull();
    }

    @Test
    public void disposeOnCancel() {
        SinkRepository<MonoSink<String>> repository = new SimpleSinkRepository<>(new AtomicLong(0));
        AtomicReference<SinkHandle> handleRef = new AtomicReference<>();
        Mono<String> mono = Mono.create(sink -> {
            SinkHandle handle = repository.put(sink);
            sink.onDispose(handle::dispose);
            handleRef.set(handle);
        });
        Disposable subscription = mono.subscribe();

        long id = handleRef.get().id();
        assertThat(repository.get(id)).isNotNull();

        subscription.dispose();

        assertThat(repository.get(id)).isNull();
    }

    @Test
    public void closeSinkOnDispose() {
        SinkRepository<AutoCloseable> repository = new SimpleSinkRepository<>(new AtomicLong(0));
        AtomicInteger closeCount = new AtomicInteger();

        SinkHandle handle = repository.put(closeCount::incrementAndGet);
        assertThat(closeCount.get()).isZero();

        handle.dispose();
        handle.dispose();

        assertThat(closeCount.get()).isEqualTo(1);
        assertThat(repository.get(handle.id())).isNull();
    }

}
