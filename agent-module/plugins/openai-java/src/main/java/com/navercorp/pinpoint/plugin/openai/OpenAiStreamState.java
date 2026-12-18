/*
 * Copyright 2026 NAVER Corp.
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

package com.navercorp.pinpoint.plugin.openai;

import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.openai.models.completions.CompletionUsage;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Per-stream accumulator, stored on the StreamResponse object returned to the caller.
 * <p>
 * Completion is recorded exactly once, at the first of:
 * <ul>
 *   <li>a chunk carrying usage and no choices (the final chunk when include_usage is requested),</li>
 *   <li>finish_reason seen for every requested choice, when include_usage was not requested,</li>
 *   <li>the end of the stream, or the caller closing it (status=closed if finish_reason was not seen for every
 *   requested choice),</li>
 *   <li>an exception thrown by the observed transform, i.e. the chunk's JSON mapping or validation (status=error),</li>
 *   <li>an exception that the SDK throws while it reads the stream: an I/O failure, an SSE error event
 *   (status=error). It is thrown under the observed transform, and seen by {@link FailureObservingStreamResponse}.</li>
 * </ul>
 * Completion therefore does not depend on the caller remembering to close the stream.
 */
public class OpenAiStreamState {

    private final AsyncContext asyncContext;
    private final long startNanos;
    private final boolean includeUsage;
    private final int expectedChoices;
    private final boolean markError;
    /** The request half, recorded with the rest of the call when the stream completes. */
    private final OpenAiCall call;
    private final AtomicBoolean completed = new AtomicBoolean(false);

    // Chunks are consumed by one thread at a time; close() may come from another, hence volatile.
    private volatile long firstChunkNanos;
    private volatile int chunks;
    private volatile int finishedChoices;
    private volatile String responseModel;
    private volatile String responseId;
    private final StringBuilder finishReasons = new StringBuilder();
    private volatile CompletionUsage usage;

    private volatile String status;
    private volatile Throwable error;
    private volatile long endNanos;

    public OpenAiStreamState(AsyncContext asyncContext, long startNanos, boolean includeUsage, int expectedChoices, boolean markError,
                             OpenAiCall call) {
        this.asyncContext = asyncContext;
        this.startNanos = startNanos;
        this.includeUsage = includeUsage;
        this.expectedChoices = expectedChoices;
        this.markError = markError;
        this.call = call;
    }

    public static OpenAiStreamState of(Object target) {
        if (target instanceof OpenAiStreamStateAccessor) {
            final Object state = ((OpenAiStreamStateAccessor) target)._$PINPOINT$_getOpenAiStreamState();
            if (state instanceof OpenAiStreamState) {
                return (OpenAiStreamState) state;
            }
        }
        return null;
    }

    public boolean isCompleted() {
        return completed.get();
    }

    public void onChunk(Object chunkObject) {
        if (completed.get()) {
            return;
        }
        chunks++;
        if (firstChunkNanos == 0L) {
            firstChunkNanos = System.nanoTime();
        }
        if (!(chunkObject instanceof ChatCompletionChunk)) {
            return;
        }
        final ChatCompletionChunk chunk = (ChatCompletionChunk) chunkObject;
        // absent on some chunks of some providers: model() and id() would throw, with a stack trace, on each of them
        if (responseModel == null) {
            try {
                responseModel = chunk._model().asKnown().orElse(null);
            } catch (Throwable ignore) {
                // ignore
            }
        }
        if (responseId == null) {
            try {
                responseId = chunk._id().asKnown().orElse(null);
            } catch (Throwable ignore) {
                // ignore
            }
        }
        int choices = 0;
        try {
            for (ChatCompletionChunk.Choice choice : chunk.choices()) {
                choices++;
                final Optional<ChatCompletionChunk.Choice.FinishReason> reason = choice.finishReason();
                if (reason.isPresent()) {
                    finishedChoices++;
                    synchronized (finishReasons) {
                        OpenAiAttributes.appendReason(finishReasons, OpenAiAttributes.finishReason(reason.get()));
                    }
                }
            }
        } catch (Throwable th) {
            OpenAiAttributes.debug("chunk.choices", th);
        }
        // The usage of the request comes on a chunk of its own, without choices. Usage on a chunk that has choices may
        // be a running count (vLLM's continuous_usage_stats sends one on every chunk): kept, but it does not end the call.
        boolean finalUsage = false;
        try {
            final Optional<CompletionUsage> chunkUsage = chunk.usage();
            if (chunkUsage.isPresent()) {
                usage = chunkUsage.get();
                finalUsage = choices == 0;
            }
        } catch (Throwable th) {
            OpenAiAttributes.debug("chunk.usage", th);
        }

        if (finalUsage || (!includeUsage && finishedChoices >= expectedChoices)) {
            complete(OpenAiConstants.STATUS_COMPLETED, null);
        }
    }

    public void onError(Throwable throwable) {
        complete(OpenAiConstants.STATUS_ERROR, throwable);
    }

    /** The caller closed the stream, or read it to its end. */
    public void onClose() {
        // not the usage: a running count says nothing of the end, and the usage chunk has completed the call already
        final String closeStatus = finishedChoices >= expectedChoices
                ? OpenAiConstants.STATUS_COMPLETED : OpenAiConstants.STATUS_CLOSED;
        complete(closeStatus, null);
    }

    private void complete(String status, Throwable throwable) {
        if (!completed.compareAndSet(false, true)) {
            return;
        }
        this.status = status;
        this.error = throwable;
        this.endNanos = System.nanoTime();
        OpenAiAttributes.recordCompletion(asyncContext, this::record);
    }

    public void record(SpanEventRecorder recorder) {
        recorder.recordServiceType(OpenAiConstants.OPENAI_INTERNAL);
        recorder.recordApi(OpenAiCompletionMethodDescriptor.STREAM);
        call.record(recorder, status, error);
        recorder.recordAttribute(OpenAiConstants.STREAM_CHUNKS, chunks);
        if (firstChunkNanos != 0L) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_TIME_TO_FIRST_CHUNK, OpenAiAttributes.toSeconds(firstChunkNanos - startNanos));
        }
        recorder.recordAttribute(AnnotationKey.GEN_AI_CLIENT_OPERATION_DURATION, OpenAiAttributes.toSeconds(endNanos - startNanos));
        if (responseModel != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_MODEL, responseModel);
        }
        if (responseId != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_ID, responseId);
        }
        final String reasons;
        synchronized (finishReasons) {
            reasons = finishReasons.toString();
        }
        if (!reasons.isEmpty()) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_FINISH_REASONS, reasons);
        }
        OpenAiAttributes.recordUsage(recorder, usage);
        if (error != null) {
            recorder.recordException(markError, error);
        }
    }
}
