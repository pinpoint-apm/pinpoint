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

package com.navercorp.pinpoint.plugin.anthropic;

import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageDeltaUsage;
import com.anthropic.models.messages.RawMessageDeltaEvent;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.Usage;
import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.common.trace.AnnotationKey;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Per-stream accumulator, stored on the StreamResponse object returned to the caller.
 * <p>
 * A Messages stream is {@code message_start}, content blocks ({@code content_block_start / _delta / _stop}),
 * {@code message_delta} (stop_reason and the final usage) and {@code message_stop}. Completion is recorded exactly
 * once, at the first of:
 * <ul>
 *   <li>{@code message_stop},</li>
 *   <li>the end of the stream, or the caller closing it (status=closed if the message had not ended),</li>
 *   <li>an exception thrown by the observed transform, i.e. the event's JSON mapping or validation (status=error),</li>
 *   <li>an exception that the SDK throws while it reads the stream: an I/O failure, an SSE error event
 *   (status=error). It is thrown under the observed transform, and seen by {@link FailureObservingStreamResponse}.</li>
 * </ul>
 * Completion therefore does not depend on the caller remembering to close the stream.
 */
public class AnthropicStreamState {

    private final AsyncContext asyncContext;
    private final long startNanos;
    private final boolean markError;
    /** The request half, recorded with the rest of the call when the stream completes. */
    private final AnthropicCall call;
    private final AtomicBoolean completed = new AtomicBoolean(false);

    // Events are consumed by one thread at a time; close() may come from another, hence volatile.
    private volatile int events;
    private volatile long firstTokenNanos;
    private volatile String responseModel;
    private volatile String responseId;
    private volatile String stopReason;
    private volatile int toolUse;

    private volatile boolean usageSeen;
    private volatile long inputTokens;
    // message_start reports the output tokens of the start (1): unknown until message_delta reports the total.
    private volatile long outputTokens = AnthropicAttributes.UNKNOWN_TOKENS;
    private volatile long cacheReadInputTokens;
    private volatile long cacheCreationInputTokens;

    private volatile String status;
    private volatile Throwable error;
    private volatile long endNanos;

    public AnthropicStreamState(AsyncContext asyncContext, long startNanos, boolean markError, AnthropicCall call) {
        this.asyncContext = asyncContext;
        this.startNanos = startNanos;
        this.markError = markError;
        this.call = call;
    }

    public static AnthropicStreamState of(Object target) {
        if (target instanceof AnthropicStreamStateAccessor) {
            final Object state = ((AnthropicStreamStateAccessor) target)._$PINPOINT$_getAnthropicStreamState();
            if (state instanceof AnthropicStreamState) {
                return (AnthropicStreamState) state;
            }
        }
        return null;
    }

    public boolean isCompleted() {
        return completed.get();
    }

    public void onEvent(Object eventObject) {
        if (completed.get()) {
            return;
        }
        events++;
        if (!(eventObject instanceof RawMessageStreamEvent)) {
            return;
        }
        final RawMessageStreamEvent event = (RawMessageStreamEvent) eventObject;
        try {
            if (event.isContentBlockDelta()) {
                // the first generated token, text or thinking
                if (firstTokenNanos == 0L) {
                    firstTokenNanos = System.nanoTime();
                }
            } else if (event.isMessageStart()) {
                onMessageStart(event.asMessageStart().message());
            } else if (event.isContentBlockStart()) {
                if (event.asContentBlockStart().contentBlock().isToolUse()) {
                    toolUse++;
                }
            } else if (event.isMessageDelta()) {
                onMessageDelta(event.asMessageDelta());
            } else if (event.isMessageStop()) {
                complete(AnthropicConstants.STATUS_COMPLETED, null);
            }
        } catch (Throwable th) {
            AnthropicAttributes.debug("stream.event", th);
        }
    }

    private void onMessageStart(Message message) {
        try {
            responseModel = AnthropicAttributes.modelName(message.model());
        } catch (Throwable th) {
            AnthropicAttributes.debug("message_start.model", th);
        }
        try {
            responseId = message.id();
        } catch (Throwable th) {
            AnthropicAttributes.debug("message_start.id", th);
        }
        try {
            final Usage usage = message.usage();
            inputTokens = usage.inputTokens();
            cacheReadInputTokens = usage.cacheReadInputTokens().orElse(0L);
            cacheCreationInputTokens = usage.cacheCreationInputTokens().orElse(0L);
            usageSeen = true;
        } catch (Throwable th) {
            AnthropicAttributes.debug("message_start.usage", th);
        }
    }

    private void onMessageDelta(RawMessageDeltaEvent delta) {
        try {
            final Optional<StopReason> reason = delta.delta().stopReason();
            if (reason.isPresent()) {
                stopReason = AnthropicAttributes.stopReason(reason.get());
            }
        } catch (Throwable th) {
            AnthropicAttributes.debug("message_delta.stop_reason", th);
        }
        try {
            // The counts of message_delta are cumulative. output_tokens is always there; the input and cache counts
            // only when the API sends them, and they then supersede those of message_start.
            final MessageDeltaUsage usage = delta.usage();
            outputTokens = usage.outputTokens();
            final Optional<Long> input = usage.inputTokens();
            if (input.isPresent()) {
                inputTokens = input.get();
            }
            final Optional<Long> cacheRead = usage.cacheReadInputTokens();
            if (cacheRead.isPresent()) {
                cacheReadInputTokens = cacheRead.get();
            }
            final Optional<Long> cacheCreation = usage.cacheCreationInputTokens();
            if (cacheCreation.isPresent()) {
                cacheCreationInputTokens = cacheCreation.get();
            }
            usageSeen = true;
        } catch (Throwable th) {
            AnthropicAttributes.debug("message_delta.usage", th);
        }
    }

    public void onError(Throwable throwable) {
        complete(AnthropicConstants.STATUS_ERROR, throwable);
    }

    /** The caller closed the stream, or read it to its end. */
    public void onClose() {
        // message_delta carries the stop reason: only message_stop, which has no data, was missed.
        final String closeStatus = stopReason != null ? AnthropicConstants.STATUS_COMPLETED : AnthropicConstants.STATUS_CLOSED;
        complete(closeStatus, null);
    }

    private void complete(String status, Throwable throwable) {
        if (!completed.compareAndSet(false, true)) {
            return;
        }
        this.status = status;
        this.error = throwable;
        this.endNanos = System.nanoTime();
        AnthropicAttributes.recordCompletion(asyncContext, this::record);
    }

    public void record(SpanEventRecorder recorder) {
        recorder.recordServiceType(AnthropicConstants.ANTHROPIC_INTERNAL);
        recorder.recordApi(AnthropicCompletionMethodDescriptor.STREAM);
        call.record(recorder, status, error);
        recorder.recordAttribute(AnthropicConstants.STREAM_EVENTS, events);
        if (firstTokenNanos != 0L) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_TIME_TO_FIRST_CHUNK, AnthropicAttributes.toSeconds(firstTokenNanos - startNanos));
        }
        recorder.recordAttribute(AnnotationKey.GEN_AI_CLIENT_OPERATION_DURATION, AnthropicAttributes.toSeconds(endNanos - startNanos));
        if (responseModel != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_MODEL, responseModel);
        }
        if (responseId != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_ID, responseId);
        }
        if (stopReason != null) {
            recorder.recordAttribute(AnnotationKey.GEN_AI_RESPONSE_FINISH_REASONS, stopReason);
        }
        if (toolUse > 0) {
            recorder.recordAttribute(AnthropicConstants.RESPONSE_TOOL_USE, toolUse);
        }
        if (usageSeen) {
            AnthropicAttributes.recordUsage(recorder, inputTokens, outputTokens, cacheReadInputTokens, cacheCreationInputTokens);
        }
        if (error != null) {
            recorder.recordException(markError, error);
        }
    }
}
