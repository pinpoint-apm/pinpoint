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

import com.navercorp.pinpoint.collector.applicationmap.service.ApplicationMapService;
import com.navercorp.pinpoint.collector.dao.TraceDao;
import com.navercorp.pinpoint.collector.event.SpanStorePublisher;
import com.navercorp.pinpoint.collector.scatter.service.ScatterService;
import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.event.SpanInsertEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HbaseOtlpTraceServiceTest {

    private static final Executor REJECTING = task -> {
        throw new RejectedExecutionException("full");
    };

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final TraceDao traceDao = mock(TraceDao.class);
    private final SpanStorePublisher publisher = mock(SpanStorePublisher.class);
    private final SpanInsertEvent event = mock(SpanInsertEvent.class);

    @BeforeEach
    void setUp() {
        when(publisher.captureContext(any(SpanBo.class))).thenReturn(event);
    }

    private HbaseOtlpTraceService newService(Executor callbackExecutor) {
        return new HbaseOtlpTraceService(traceDao,
                mock(ScatterService.class),
                mock(ApplicationMapService.class),
                publisher,
                callbackExecutor,
                registry);
    }

    private double count(String name) {
        return registry.counter(name).count();
    }

    @Test
    void insertSpan_rejectedCallback_runsOnCompletingThread() {
        // Pending future completed later (the normal HBase path): the rejected callback must still run.
        CompletableFuture<Void> future = new CompletableFuture<>();
        when(traceDao.asyncInsert(any(SpanBo.class))).thenReturn(future);
        HbaseOtlpTraceService service = newService(REJECTING);

        service.insertSpan(new SpanBo());
        future.completeExceptionally(new RuntimeException("hbase put failed"));

        verify(publisher).publishEvent(event, false);
        assertThat(count("collector.otlptrace.span.async-insert.error")).isEqualTo(1);
        assertThat(count("collector.otlptrace.span.insert-callback.rejected")).isEqualTo(1);
    }

    @Test
    void insertSpan_alreadyFailedFuture_rejectedCallback_doesNotThrow() {
        // Poller-queue OVERFLOW returns an already-failed future: a rejection must not be thrown back
        // into insertSpan (that would fail the whole export batch).
        when(traceDao.asyncInsert(any(SpanBo.class)))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("OVERFLOW")));
        HbaseOtlpTraceService service = newService(REJECTING);

        assertThatCode(() -> service.insertSpan(new SpanBo())).doesNotThrowAnyException();

        verify(publisher).publishEvent(event, false);
        assertThat(count("collector.otlptrace.span.async-insert.error")).isEqualTo(1);
        assertThat(count("collector.otlptrace.span.insert-callback.rejected")).isEqualTo(1);
    }

    @Test
    void insertSpan_success_callbackOnExecutor_notCountedAsRejected() {
        when(traceDao.asyncInsert(any(SpanBo.class))).thenReturn(CompletableFuture.completedFuture(null));
        HbaseOtlpTraceService service = newService(Runnable::run);

        service.insertSpan(new SpanBo());

        verify(publisher).publishEvent(event, true);
        assertThat(count("collector.otlptrace.span.async-insert.error")).isZero();
        assertThat(count("collector.otlptrace.span.insert-callback.rejected")).isZero();
    }
}
