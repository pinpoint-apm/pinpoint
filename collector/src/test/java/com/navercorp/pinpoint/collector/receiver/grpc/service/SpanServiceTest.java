/*
 * Copyright 2026 NAVER Corp.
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

package com.navercorp.pinpoint.collector.receiver.grpc.service;

import com.google.protobuf.Empty;
import com.navercorp.pinpoint.collector.handler.SimpleHandler;
import com.navercorp.pinpoint.grpc.trace.PSpan;
import com.navercorp.pinpoint.grpc.trace.PSpanChunk;
import com.navercorp.pinpoint.grpc.trace.PSpanMessage;
import com.navercorp.pinpoint.grpc.trace.PSpanResultBatch;
import com.navercorp.pinpoint.io.request.UidFetcher;
import com.navercorp.pinpoint.io.request.UidFetcherStreamService;
import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static com.navercorp.pinpoint.collector.receiver.grpc.service.SpanEventLimitTest.batch;
import static com.navercorp.pinpoint.collector.receiver.grpc.service.SpanEventLimitTest.span;
import static com.navercorp.pinpoint.collector.receiver.grpc.service.SpanEventLimitTest.spanChunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The span event count of a message is checked before the message is handed to the worker executor.
 */
@ExtendWith(MockitoExtension.class)
class SpanServiceTest {

    private static final int MAX_PER_SPAN = 10;
    private static final int MAX_PER_BATCH = 25;

    @Mock
    private SimpleHandler<PSpan> spanHandler;
    @Mock
    private SimpleHandler<PSpanChunk> spanChunkHandler;
    @Mock
    private UidFetcherStreamService uidFetcherStreamService;
    @Mock
    private UidFetcher uidFetcher;
    @Mock
    private StreamObserver<PSpanResultBatch> batchResponse;
    @Mock
    private ServerCallStreamObserver<Empty> streamResponse;

    private final List<Runnable> queued = new ArrayList<>();

    private SpanService spanService;

    @BeforeEach
    void setUp() {
        lenient().when(uidFetcherStreamService.newUidFetcher()).thenReturn(uidFetcher);
        spanService = new SpanService(spanHandler, spanChunkHandler, uidFetcherStreamService, queued::add,
                new DefaultServerRequestFactory(), StreamCloseOnError.FALSE, new SpanEventLimit(MAX_PER_SPAN, MAX_PER_BATCH));
    }

    @Test
    void sendSpanBatch_withinLimit_isQueued() {
        spanService.sendSpanBatch(batch(span(MAX_PER_SPAN), spanChunk(MAX_PER_SPAN), span(5)), batchResponse);

        assertThat(queued).hasSize(1);
        verify(batchResponse, never()).onError(any());
    }

    @Test
    void sendSpanBatch_spanOverPerSpanLimit_isRejectedBeforeQueueing() {
        spanService.sendSpanBatch(batch(span(1), span(MAX_PER_SPAN + 1)), batchResponse);

        assertThat(queued).isEmpty();
        assertInvalidArgument();
    }

    @Test
    void sendSpanBatch_spanChunkOverPerSpanLimit_isRejectedBeforeQueueing() {
        spanService.sendSpanBatch(batch(spanChunk(MAX_PER_SPAN + 1)), batchResponse);

        assertThat(queued).isEmpty();
        assertInvalidArgument();
    }

    @Test
    void sendSpanBatch_totalOverPerBatchLimit_isRejectedBeforeQueueing() {
        spanService.sendSpanBatch(batch(span(MAX_PER_SPAN), span(MAX_PER_SPAN), span(6)), batchResponse);

        assertThat(queued).isEmpty();
        assertInvalidArgument();
    }

    @Test
    void sendSpan_withinLimit_isQueued() {
        StreamObserver<PSpanMessage> stream = spanService.sendSpan(streamResponse);

        stream.onNext(span(MAX_PER_SPAN));
        stream.onNext(spanChunk(MAX_PER_SPAN));

        assertThat(queued).hasSize(2);
    }

    @Test
    void sendSpan_overPerSpanLimit_isDroppedBeforeQueueing() {
        StreamObserver<PSpanMessage> stream = spanService.sendSpan(streamResponse);

        stream.onNext(span(MAX_PER_SPAN + 1));
        stream.onNext(spanChunk(MAX_PER_SPAN + 1));

        assertThat(queued).isEmpty();
        // the stream stays open for the following messages
        verify(streamResponse, never()).onError(any());
        stream.onNext(span(1));
        assertThat(queued).hasSize(1);
    }

    private void assertInvalidArgument() {
        ArgumentCaptor<Throwable> error = ArgumentCaptor.forClass(Throwable.class);
        verify(batchResponse).onError(error.capture());
        assertThat(Status.fromThrowable(error.getValue()).getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        verify(batchResponse, never()).onNext(any());
    }
}
