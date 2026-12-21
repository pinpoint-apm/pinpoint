/*
 * Copyright 2024 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.realtime.collector.sink;

import com.google.protobuf.Empty;
import com.navercorp.pinpoint.grpc.trace.PCmdActiveThreadCountRes;
import io.grpc.stub.ServerCallStreamObserver;
import reactor.core.publisher.FluxSink;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;

public class ActiveThreadCountPublisher implements Publisher<PCmdActiveThreadCountRes>, AutoCloseable {

    @SuppressWarnings("rawtypes")
    private static final AtomicReferenceFieldUpdater<ActiveThreadCountPublisher, ServerCallStreamObserver> STREAM_OBSERVER
            = AtomicReferenceFieldUpdater.newUpdater(ActiveThreadCountPublisher.class, ServerCallStreamObserver.class, "streamObserver");

    private final FluxSink<PCmdActiveThreadCountRes> sink;
    // set by the gRPC thread of the agent stream, read by the thread disposing the sink
    private volatile ServerCallStreamObserver<Empty> streamObserver;

    public ActiveThreadCountPublisher(FluxSink<PCmdActiveThreadCountRes> sink) {
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    @Override
    public void publish(PCmdActiveThreadCountRes response) {
        this.sink.next(response);
    }

    @Override
    public void error(Throwable throwable) {
        this.sink.error(throwable);
    }

    public void complete() {
        this.sink.complete();
    }

    /**
     * @return false if another stream observer was already set, which is kept
     */
    public boolean setStreamObserver(ServerCallStreamObserver<Empty> streamObserver) {
        return STREAM_OBSERVER.compareAndSet(this, null, streamObserver);
    }

    /**
     * Called when the sink is removed from the repository.
     */
    @Override
    public void close() {
        closeStream();
    }

    // completes the stream of the agent, not the sink
    private void closeStream() {
        final ServerCallStreamObserver<Empty> observer = this.streamObserver;
        if (observer != null && observer.isReady()) {
            observer.onCompleted();
        }
    }
}
