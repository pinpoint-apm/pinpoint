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
import com.navercorp.pinpoint.collector.monitor.MonitoringExecutors;
import com.navercorp.pinpoint.collector.monitor.micrometer.MicrometerThreadPoolExecutorFactoryProvider;
import com.navercorp.pinpoint.collector.scatter.service.ScatterService;
import com.navercorp.pinpoint.common.hbase.async.AsyncPollerThread;
import com.navercorp.pinpoint.common.server.bo.SpanBo;
import com.navercorp.pinpoint.common.server.event.SpanInsertEvent;
import com.navercorp.pinpoint.common.server.executor.ThreadPoolExecutorCustomizer;
import com.navercorp.pinpoint.common.server.thread.MonitoringExecutorProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolExecutorFactoryBean;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs {@link HbaseOtlpTraceService} against the executor that production builds
 * ({@code MonitoringExecutors} -> {@code ExecutorFactoryBean}, monitored or plain), saturated for real.
 * {@link CallerRunsOnRejectExecutor} only works if that executor throws on rejection;
 * {@link HbaseOtlpTraceServiceTest} assumes it with a fake executor, this test verifies it.
 */
class HbaseOtlpTraceServiceExecutorChainTest {

    private static final String BEAN_NAME = "otlpTraceInsertCallbackExecutor";
    private static final String CALLBACK_REJECTED = "collector.otlptrace.span.insert-callback.rejected";
    private static final String ASYNC_INSERT_ERROR = "collector.otlptrace.span.async-insert.error";

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final TraceDao traceDao = mock(TraceDao.class);
    private final SpanStorePublisher publisher = mock(SpanStorePublisher.class);
    private final SpanInsertEvent event = mock(SpanInsertEvent.class);
    private final AtomicReference<String> callbackThread = new AtomicReference<>();
    private final CountDownLatch release = new CountDownLatch(1);

    private ThreadPoolExecutorFactoryBean factoryBean;

    @BeforeEach
    void setUp() {
        when(publisher.captureContext(any(SpanBo.class))).thenReturn(event);
        doAnswer(invocation -> {
            callbackThread.set(Thread.currentThread().getName());
            return null;
        }).when(publisher).publishEvent(any(SpanInsertEvent.class), anyBoolean());
    }

    @AfterEach
    void tearDown() {
        release.countDown();
        if (factoryBean != null) {
            factoryBean.destroy();
        }
    }

    // Same construction as OtlpTraceCollectorGrpcModule#otlpTraceInsertCallbackExecutor, 1 thread / queue 1.
    private ExecutorService newCallbackExecutor(boolean monitorEnable) {
        MonitoringExecutorProperties properties = new MonitoringExecutorProperties();
        properties.setCorePoolSize(1);
        properties.setMaxPoolSize(1);
        properties.setQueueCapacity(1);
        properties.setMonitorEnable(monitorEnable);

        MonitoringExecutors executors = new MonitoringExecutors(
                new ThreadPoolExecutorCustomizer(), new MicrometerThreadPoolExecutorFactoryProvider(registry));
        this.factoryBean = executors.newExecutorFactoryBean(properties, BEAN_NAME);
        this.factoryBean.afterPropertiesSet();
        return this.factoryBean.getObject();
    }

    // Occupies the only thread and the only queue slot, so the next task is rejected.
    private void saturate(ExecutorService executor) throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        executor.execute(() -> {
            started.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        executor.execute(() -> {
        });
    }

    private HbaseOtlpTraceService newService(ExecutorService callbackExecutor) {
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
    void saturatedExecutor_alreadyFailedFuture_callbackRunsOnCaller_monitoredExecutor() throws InterruptedException {
        saturatedExecutor_alreadyFailedFuture_callbackRunsOnCaller(true);
    }

    @Test
    void saturatedExecutor_alreadyFailedFuture_callbackRunsOnCaller_plainExecutor() throws InterruptedException {
        saturatedExecutor_alreadyFailedFuture_callbackRunsOnCaller(false);
    }

    @Test
    void saturatedExecutor_pendingFuture_callbackRunsOnCompletingThread_monitoredExecutor() throws InterruptedException {
        saturatedExecutor_pendingFuture_callbackRunsOnCompletingThread(true);
    }

    @Test
    void saturatedExecutor_pendingFuture_callbackRunsOnCompletingThread_plainExecutor() throws InterruptedException {
        saturatedExecutor_pendingFuture_callbackRunsOnCompletingThread(false);
    }

    @Test
    void idleExecutor_callbackRunsOnCallbackThread_monitoredExecutor() {
        idleExecutor_callbackRunsOnCallbackThread(true);
    }

    @Test
    void idleExecutor_callbackRunsOnCallbackThread_plainExecutor() {
        idleExecutor_callbackRunsOnCallbackThread(false);
    }

    private void saturatedExecutor_alreadyFailedFuture_callbackRunsOnCaller(boolean monitorEnable) throws InterruptedException {
        // Poller-queue OVERFLOW: asyncInsert returns an already-failed future, so whenCompleteAsync
        // submits the callback from inside insertSpan.
        when(traceDao.asyncInsert(any(SpanBo.class)))
                .thenReturn(CompletableFuture.failedFuture(AsyncPollerThread.OVERFLOW));
        ExecutorService executor = newCallbackExecutor(monitorEnable);
        HbaseOtlpTraceService service = newService(executor);
        saturate(executor);

        assertThatCode(() -> service.insertSpan(new SpanBo())).doesNotThrowAnyException();

        verify(publisher).publishEvent(event, false);
        assertThat(callbackThread.get()).isEqualTo(Thread.currentThread().getName());
        assertThat(count(ASYNC_INSERT_ERROR)).isEqualTo(1);
        assertThat(count(CALLBACK_REJECTED)).isEqualTo(1);
        if (monitorEnable) {
            // The executor's own counter is bumped by the same rejection.
            assertThat(count(BEAN_NAME + ".rejected")).isEqualTo(1);
        }
    }

    private void saturatedExecutor_pendingFuture_callbackRunsOnCompletingThread(boolean monitorEnable) throws InterruptedException {
        CompletableFuture<Void> future = new CompletableFuture<>();
        when(traceDao.asyncInsert(any(SpanBo.class))).thenReturn(future);
        ExecutorService executor = newCallbackExecutor(monitorEnable);
        HbaseOtlpTraceService service = newService(executor);
        saturate(executor);

        service.insertSpan(new SpanBo());
        Thread completer = new Thread(() -> future.complete(null), "hbase-completer");
        completer.start();
        completer.join(5000);

        verify(publisher).publishEvent(event, true);
        assertThat(callbackThread.get()).isEqualTo("hbase-completer");
        assertThat(count(ASYNC_INSERT_ERROR)).isZero();
        assertThat(count(CALLBACK_REJECTED)).isEqualTo(1);
    }

    private void idleExecutor_callbackRunsOnCallbackThread(boolean monitorEnable) {
        when(traceDao.asyncInsert(any(SpanBo.class))).thenReturn(CompletableFuture.completedFuture(null));
        ExecutorService executor = newCallbackExecutor(monitorEnable);
        HbaseOtlpTraceService service = newService(executor);

        service.insertSpan(new SpanBo());

        verify(publisher, timeout(5000)).publishEvent(event, true);
        assertThat(callbackThread.get()).startsWith(BEAN_NAME);
        assertThat(count(CALLBACK_REJECTED)).isZero();
    }
}
