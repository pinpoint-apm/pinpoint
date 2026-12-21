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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * @author youngjin.kim2
 */
public class SimpleSinkRepository<T> implements SinkRepository<T> {

    private final Logger logger = LogManager.getLogger(this.getClass());

    private final AtomicLong idCounter;
    private final Map<Long, T> map = new ConcurrentHashMap<>();

    SimpleSinkRepository(AtomicLong idCounter) {
        this.idCounter = Objects.requireNonNull(idCounter, "idCounter");
    }

    @Override
    public SinkHandle put(T sink) {
        long id = idCounter.incrementAndGet();
        this.map.put(id, sink);
        return new SimpleSinkHandle(id);
    }

    @Override
    public T get(long id) {
        return this.map.get(id);
    }

    // closes the removed sink if it is AutoCloseable
    private void invalidate(long id) {
        final T sink = this.map.remove(id);
        if (sink instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception e) {
                logger.warn("Failed to close sink: {}", id, e);
            }
        }
    }

    @Override
    public void error(long id, Throwable th) {
        T t = this.map.get(id);
        if (t instanceof Publisher<?> publisher) {
            publisher.error(th);
        }
    }

    private class SimpleSinkHandle implements SinkHandle {
        private final long id;

        private SimpleSinkHandle(long id) {
            this.id = id;
        }

        @Override
        public long id() {
            return id;
        }

        @Override
        public void dispose() {
            invalidate(id);
        }

        @Override
        public String toString() {
            return "SinkHandle{id=" + id + '}';
        }
    }
}
