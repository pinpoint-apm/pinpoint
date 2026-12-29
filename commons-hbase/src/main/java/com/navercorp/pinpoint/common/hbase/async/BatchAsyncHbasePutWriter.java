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

import com.navercorp.pinpoint.common.util.concurrent.FutureUtils;
import org.apache.hadoop.hbase.TableName;
import org.apache.hadoop.hbase.client.AsyncBufferedMutator;
import org.apache.hadoop.hbase.client.Put;

import java.io.Closeable;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Writes puts through one {@link AsyncBufferedMutator} per table.
 * The mutator is kept for the lifetime of this writer,
 * so the puts of every thread are collected in the same buffer and sent as a batch.
 */
public class BatchAsyncHbasePutWriter implements HbasePutWriter, Closeable {
    private final AsyncBufferedMutatorFactory mutatorFactory;
    private final ConcurrentMap<TableName, AsyncBufferedMutator> mutators = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public BatchAsyncHbasePutWriter(AsyncBufferedMutatorFactory mutatorFactory) {
        this.mutatorFactory = Objects.requireNonNull(mutatorFactory, "mutatorFactory");
    }

    @Override
    public CompletableFuture<Void> put(TableName tableName, Put put) {
        if (closed) {
            return CompletableFuture.failedFuture(newClosedException());
        }
        AsyncBufferedMutator mutator = getBufferedMutator(tableName);
        return mutator.mutate(put);
    }

    @Override
    public List<CompletableFuture<Void>> put(TableName tableName, List<Put> puts) {
        if (closed) {
            return FutureUtils.newFutureList(() -> CompletableFuture.failedFuture(newClosedException()), puts.size());
        }
        AsyncBufferedMutator mutator = getBufferedMutator(tableName);
        return mutator.mutate(puts);
    }

    private AsyncBufferedMutator getBufferedMutator(TableName tableName) {
        // lock-free for a table that already has a mutator
        final AsyncBufferedMutator mutator = mutators.get(tableName);
        if (mutator != null) {
            return mutator;
        }
        return mutators.computeIfAbsent(tableName, mutatorFactory::getBufferedMutator);
    }

    private IllegalStateException newClosedException() {
        return new IllegalStateException("closed");
    }

    /**
     * Flushes the puts left in the buffers. It does not wait for the flushed puts to complete.
     */
    @Override
    public void close() {
        this.closed = true;
        for (AsyncBufferedMutator mutator : mutators.values()) {
            mutator.close();
        }
    }

    @Override
    public String toString() {
        return "BatchAsyncHbasePutWriter{" +
                "mutatorFactory=" + mutatorFactory +
                '}';
    }
}
