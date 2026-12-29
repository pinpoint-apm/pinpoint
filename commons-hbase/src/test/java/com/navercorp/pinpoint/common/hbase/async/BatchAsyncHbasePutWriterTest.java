package com.navercorp.pinpoint.common.hbase.async;

import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.AsyncBufferedMutator;
import org.apache.hadoop.hbase.client.Put;
import org.apache.hadoop.hbase.util.Bytes;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BatchAsyncHbasePutWriterTest {

    private final TableName table1 = TableName.valueOf("table1");
    private final TableName table2 = TableName.valueOf("table2");
    private final Put put = new Put(Bytes.toBytes("row"));

    @Test
    void put_reusesMutatorOfTable() {
        AsyncBufferedMutator mutator1 = mock(AsyncBufferedMutator.class);
        AsyncBufferedMutator mutator2 = mock(AsyncBufferedMutator.class);
        AsyncBufferedMutatorFactory factory = mock(AsyncBufferedMutatorFactory.class);
        when(factory.getBufferedMutator(table1)).thenReturn(mutator1);
        when(factory.getBufferedMutator(table2)).thenReturn(mutator2);

        BatchAsyncHbasePutWriter writer = new BatchAsyncHbasePutWriter(factory);
        writer.put(table1, put);
        writer.put(table1, put);
        writer.put(table2, List.of(put));

        verify(factory, times(1)).getBufferedMutator(table1);
        verify(factory, times(1)).getBufferedMutator(table2);
        verify(mutator1, times(2)).mutate(put);
        verify(mutator2).mutate(List.of(put));
    }

    @Test
    void put_concurrentFirstPuts_createOneMutator() throws Exception {
        final int threads = 16;
        AsyncBufferedMutator mutator = mock(AsyncBufferedMutator.class);
        AtomicInteger created = new AtomicInteger();
        AsyncBufferedMutatorFactory factory = new AsyncBufferedMutatorFactory() {
            @Override
            public AsyncBufferedMutator getBufferedMutator(TableName tableName, ExecutorService pool) {
                throw new UnsupportedOperationException();
            }

            @Override
            public AsyncBufferedMutator getBufferedMutator(TableName tableName) {
                created.incrementAndGet();
                return mutator;
            }
        };
        BatchAsyncHbasePutWriter writer = new BatchAsyncHbasePutWriter(factory);

        CyclicBarrier barrier = new CyclicBarrier(threads);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Void>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    barrier.await();
                    writer.put(table1, put);
                    return null;
                }));
            }
            for (Future<Void> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(created).hasValue(1);
        verify(mutator, times(threads)).mutate(put);
    }

    @Test
    void close_closesMutators() {
        AsyncBufferedMutator mutator1 = mock(AsyncBufferedMutator.class);
        AsyncBufferedMutator mutator2 = mock(AsyncBufferedMutator.class);
        AsyncBufferedMutatorFactory factory = mock(AsyncBufferedMutatorFactory.class);
        when(factory.getBufferedMutator(table1)).thenReturn(mutator1);
        when(factory.getBufferedMutator(table2)).thenReturn(mutator2);

        BatchAsyncHbasePutWriter writer = new BatchAsyncHbasePutWriter(factory);
        writer.put(table1, put);
        writer.put(table2, put);
        writer.close();

        // AsyncBufferedMutator.close() flushes the buffer
        verify(mutator1).close();
        verify(mutator2).close();
    }

    @Test
    void put_afterClose_fails() {
        AsyncBufferedMutatorFactory factory = mock(AsyncBufferedMutatorFactory.class);

        BatchAsyncHbasePutWriter writer = new BatchAsyncHbasePutWriter(factory);
        writer.close();

        CompletableFuture<Void> future = writer.put(table1, put);
        List<CompletableFuture<Void>> futures = writer.put(table1, List.of(put, put));

        assertThat(future).isCompletedExceptionally();
        assertThat(futures).hasSize(2).allMatch(CompletableFuture::isCompletedExceptionally);
        verify(factory, never()).getBufferedMutator(any(TableName.class));
    }
}
