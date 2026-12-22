/*
 * Copyright 2025 NAVER Corp.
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
import com.navercorp.pinpoint.common.profiler.logging.ThrottledLogger;
import com.navercorp.pinpoint.common.server.io.MessageTypes;
import com.navercorp.pinpoint.common.server.io.ServerRequest;
import com.navercorp.pinpoint.grpc.MessageFormatUtils;
import com.navercorp.pinpoint.grpc.server.ServerContext;
import com.navercorp.pinpoint.grpc.trace.PSpan;
import com.navercorp.pinpoint.grpc.trace.PSpanChunk;
import com.navercorp.pinpoint.grpc.trace.PSpanMessage;
import com.navercorp.pinpoint.grpc.trace.PSpanMessageBatch;
import com.navercorp.pinpoint.grpc.trace.PSpanResultBatch;
import com.navercorp.pinpoint.grpc.trace.SpanGrpc;
import com.navercorp.pinpoint.io.request.UidFetcher;
import com.navercorp.pinpoint.io.request.UidFetcherStreamService;
import io.grpc.Context;
import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * @author jaehong.kim
 */
public class SpanService extends SpanGrpc.SpanImplBase {
    private static final Status EXECUTOR_REJECTED = Status.RESOURCE_EXHAUSTED.withDescription("Executor rejected");
    private static final Status SPAN_EVENT_LIMIT_EXCEEDED = Status.INVALID_ARGUMENT.withDescription("Too many span events");

    private final Logger logger = LogManager.getLogger(this.getClass());
    private final boolean isDebug = logger.isDebugEnabled();
    private final ThrottledLogger tLogger = ThrottledLogger.getUncountedIntervalLogger(logger);
    private final ServiceNotFoundChecker serviceNotFoundChecker = new ServiceNotFoundChecker(logger);

    private final AtomicLong serverStreamId = new AtomicLong();

    private final SimpleHandler<PSpan> spanHandler;
    private final SimpleHandler<PSpanChunk> spanCheckHandler;

    private final Executor executor;
    private final ServerRequestFactory serverRequestFactory;
    private final StreamCloseOnError streamCloseOnError;
    private final UidFetcherStreamService uidFetcherStreamService;
    private final SpanEventLimit spanEventLimit;

    public SpanService(SimpleHandler<PSpan> spanHandler,
                       SimpleHandler<PSpanChunk> spanCheckHandler,
                       UidFetcherStreamService uidFetcherStreamService,
                       Executor executor,
                       ServerRequestFactory serverRequestFactory,
                       StreamCloseOnError streamCloseOnError,
                       SpanEventLimit spanEventLimit) {
        this.spanHandler = Objects.requireNonNull(spanHandler, "spanHandler");
        this.spanCheckHandler = Objects.requireNonNull(spanCheckHandler, "spanCheckHandler");

        this.uidFetcherStreamService = Objects.requireNonNull(uidFetcherStreamService, "uidFetcherStreamService");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.serverRequestFactory = Objects.requireNonNull(serverRequestFactory, "serverRequestFactory");
        this.streamCloseOnError = Objects.requireNonNull(streamCloseOnError, "streamCloseOnError");
        this.spanEventLimit = Objects.requireNonNull(spanEventLimit, "spanEventLimit");
    }

    @Override
    public void sendSpanBatch(PSpanMessageBatch request, StreamObserver<PSpanResultBatch> responseObserver) {
        final Context current = Context.current();
        // checked before queueing: a queued batch keeps every parsed span event until a worker takes it
        if (!spanEventLimit.accept(request)) {
            tLogger.warn("Failed to request. Too many span events. spans:{} spanEvents:{} limit:{} header:{}",
                    request.getSpanCount(), SpanEventLimit.spanEventCount(request), spanEventLimit, ServerContext.getAgentInfo(current));
            responseObserver.onError(SPAN_EVENT_LIMIT_EXCEEDED.asException());
            return;
        }
        final Runnable batchTask = current.wrap(() -> handleSpanBatch(current, request, responseObserver));
        try {
            executor.execute(batchTask);
        } catch (RejectedExecutionException e) {
            logger.warn("Failed to request. Executor rejected. header:{}", ServerContext.getAgentInfo(current));
            responseObserver.onError(EXECUTOR_REJECTED.asException());
        }
    }

    private void handleSpanBatch(Context current, PSpanMessageBatch request, StreamObserver<PSpanResultBatch> responseObserver) {
        final UidFetcher fetcher = uidFetcherStreamService.newUidFetcher();
        final SpanBatchErrorResult errorReporter = new SpanBatchErrorResult();
        final String serviceName = ServerContext.getAgentInfo(current).getServiceName();
        if (serviceNotFoundChecker.isServiceNotFoundNow(serviceName, fetcher)) {
            // discard silently
            responseObserver.onNext(PSpanResultBatch.getDefaultInstance());
            responseObserver.onCompleted();
            return;
        }
        for (PSpanMessage spanMessage : request.getSpanList()) {
            if (isDebug) {
                logger.debug("SendSpanList PSpanMessage={}", MessageFormatUtils.debugLog(spanMessage));
            }
            if (spanMessage.hasSpan()) {
                final PSpan span = spanMessage.getSpan();
                final ServerRequest<PSpan> serverRequest = serverRequestFactory.newServerRequest(current, fetcher, MessageTypes.SPAN, span);
                handleSpan(spanHandler, serverRequest, errorReporter);
            } else if (spanMessage.hasSpanChunk()) {
                final PSpanChunk spanChunk = spanMessage.getSpanChunk();
                final ServerRequest<PSpanChunk> serverRequest = serverRequestFactory.newServerRequest(current, fetcher, MessageTypes.SPANCHUNK, spanChunk);
                handleSpan(spanCheckHandler, serverRequest, errorReporter);
            }
        }
        responseObserver.onNext(errorReporter.buildResultBatch());
        responseObserver.onCompleted();
    }

    private <T> void handleSpan(SimpleHandler<T> handler, ServerRequest<T> request, SpanBatchErrorResult errorReporter) {
        try {
            handler.handleSimple(request);
        } catch (Throwable e) {
            logger.warn("Failed to handle. messageTypes={} header={} spanErrorId={}", request.getMessageType(), request.getHeader(), errorReporter.getErrorId(), e);
            errorReporter.recordException(e);
        }
    }

    @Override
    public StreamObserver<PSpanMessage> sendSpan(final StreamObserver<Empty> responseStream) {
        final ServerCallStreamObserver<Empty> responseObserver = (ServerCallStreamObserver<Empty>) responseStream;
        long streamId = serverStreamId.incrementAndGet();

        UidFetcher fetcher = uidFetcherStreamService.newUidFetcher();
        return new ServerCallStream<>(logger, streamId, fetcher, responseObserver, this::messageDispatch, streamCloseOnError, Empty::getDefaultInstance);
    }


    private void messageDispatch(ServerCallStream<PSpanMessage, Empty> call, PSpanMessage spanMessage, ServerCallStream<PSpanMessage, Empty> responseObserver) {
        if (isDebug) {
            logger.debug("Send PSpan={}", MessageFormatUtils.debugLog(spanMessage));
        }

        final Context current = Context.current();
        if (!spanEventLimit.accept(spanMessage)) {
            tLogger.warn("Failed to request. Too many span events. spanEvents:{} limit:{} header:{}",
                    SpanEventLimit.spanEventCount(spanMessage), spanEventLimit, ServerContext.getAgentInfo(current));
            return;
        }
        final Runnable spanTask = current.wrap(() -> spanDispatch(current, spanMessage, call, responseObserver));
        try {
            executor.execute(spanTask);
        } catch (RejectedExecutionException e) {
            tLogger.warn("Failed to request. Executor rejected. header:{}", ServerContext.getAgentInfo(current));
        }
    }

    private void spanDispatch(Context context, PSpanMessage spanMessage, ServerCallStream<PSpanMessage, Empty> call, ServerCallStream<PSpanMessage, Empty> responseObserver) {
        final String serviceName = ServerContext.getAgentInfo(context).getServiceName();
        if (serviceNotFoundChecker.isServiceNotFoundNow(serviceName, call.getUidFetcher())) {
            return;
        }

        if (spanMessage.hasSpan()) {
            PSpan span = spanMessage.getSpan();
            UidFetcher fetcher = call.getUidFetcher();
            ServerRequest<PSpan> request = serverRequestFactory.newServerRequest(context, fetcher, MessageTypes.SPAN, span);
            this.dispatch(this.spanHandler, request, responseObserver);
        } else if (spanMessage.hasSpanChunk()) {
            PSpanChunk spanChunk = spanMessage.getSpanChunk();
            UidFetcher fetcher = call.getUidFetcher();
            ServerRequest<PSpanChunk> request = serverRequestFactory.newServerRequest(context, fetcher, MessageTypes.SPANCHUNK, spanChunk);
            this.dispatch(this.spanCheckHandler, request, responseObserver);
        } else {
            if (logger.isInfoEnabled()) {
                logger.info("Found empty span message, header:{}", ServerContext.getAgentInfo(context));
            }
        }
    }

    private <T> void dispatch(SimpleHandler<T> handler,
                              ServerRequest<T> request,
                              ServerCallStream<PSpanMessage, Empty> responseObserver) {
        try {
            handler.handleSimple(request);
        } catch (Throwable e) {
            logger.warn("Failed to request. header={}", request.getHeader(), e);
            responseObserver.onNextError(e);
        }
    }

}