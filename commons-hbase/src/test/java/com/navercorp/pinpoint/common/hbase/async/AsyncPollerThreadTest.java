package com.navercorp.pinpoint.common.hbase.async;

import com.navercorp.pinpoint.common.util.concurrent.FutureUtils;
import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.Put;
import org.apache.hadoop.hbase.client.Row;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;


class AsyncPollerThreadTest {
    private final Random random = new Random();
    TableName table = TableName.valueOf("table");

    @Test
//    @RepeatedTest(5)
    void write() throws Exception {
        TableWriterFactory factory = tableName -> this::putAll;

        AsyncPollerOption option = new AsyncPollerOption();
        option.setQueueSize(100);
        option.setWriteBufferSize(100);
        option.setWriteBufferPeriodicFlush(200);

        AsyncPollerThread poller = new AsyncPollerThread("test", factory, option);

        Put put1 = new Put(nextBytes(8));
        Put put2 = new Put(nextBytes(9));
        Put put3 = new Put(nextBytes(10));

        List<CompletableFuture<Void>> future1 = poller.write(this.table, List.of(put1));
        List<CompletableFuture<Void>> future2 = poller.write(this.table, List.of(put2, put3));


        Assertions.assertNull(awaitAndGet(future1, 0));

        Assertions.assertNull(awaitAndGet(future2, 0));
        Assertions.assertNull(awaitAndGet(future2, 1));

        List<CompletableFuture<Void>> future4 = poller.write(this.table, List.of(put1));
        Assertions.assertNull(awaitAndGet(future4, 0));

        poller.close();
    }

    @Test
    void write_queueOverflow() throws Exception {
        CountDownLatch firstBatch = new CountDownLatch(1);
        TableWriterFactory factory = tableName -> puts -> {
            if (firstBatch.getCount() > 0) {
                firstBatch.countDown();
                // keeps the poller thread here until close() interrupts it, so that the queue fills up
                awaitInterrupt();
            }
            return putAll(puts);
        };

        AsyncPollerOption option = new AsyncPollerOption();
        option.setQueueSize(2);
        option.setWriteBufferSize(1);

        AsyncPollerThread poller = new AsyncPollerThread("test", factory, option);
        try {
            Put put = new Put(nextBytes(8));
            poller.write(this.table, List.of(put));
            Assertions.assertTrue(firstBatch.await(3, TimeUnit.SECONDS));
            // fills the queue
            poller.write(this.table, List.of(put));
            poller.write(this.table, List.of(put));

            List<CompletableFuture<Void>> overflow = poller.write(this.table, List.of(put, put));

            Assertions.assertEquals(2, overflow.size());
            for (CompletableFuture<Void> future : overflow) {
                ExecutionException e = Assertions.assertThrows(ExecutionException.class, future::get);
                Assertions.assertSame(AsyncPollerThread.OVERFLOW, e.getCause());
            }
        } finally {
            poller.close();
        }
    }

    private static void awaitInterrupt() {
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException ignored) {
            // close() was called
        }
    }

    private byte[] nextBytes(int size) {
        byte[] bytes = new byte[size];
        random.nextBytes(bytes);
        return bytes;
    }

    private Void awaitAndGet(List<CompletableFuture<Void>> listFuture, int index) throws Exception {
        CompletableFuture<Void> future = listFuture.get(index);
        return future.get(1000, TimeUnit.MILLISECONDS);
    }

    private <T> List<CompletableFuture<T>> putAll(List<? extends Row> list) {
        return FutureUtils.newFutureList(() -> CompletableFuture.completedFuture(null), list.size());
    }
}