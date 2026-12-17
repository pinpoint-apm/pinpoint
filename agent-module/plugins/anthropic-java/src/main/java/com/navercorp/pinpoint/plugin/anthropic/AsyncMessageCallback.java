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

import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.common.trace.AnnotationKey;

import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;

/** whenComplete callback for MessageServiceAsyncImpl.create. A class, not a lambda, on purpose. */
public final class AsyncMessageCallback implements BiConsumer<Object, Throwable> {
    private final AsyncContext asyncContext;
    private final long startNanos;
    private final boolean markError;
    /** The request half, recorded with the rest of the call when the future completes. */
    private final AnthropicCall call;

    private volatile Object result;
    private volatile Throwable error;
    private volatile long endNanos;

    public AsyncMessageCallback(AsyncContext asyncContext, long startNanos, boolean markError, AnthropicCall call) {
        this.asyncContext = asyncContext;
        this.startNanos = startNanos;
        this.markError = markError;
        this.call = call;
    }

    @Override
    public void accept(Object result, Throwable throwable) {
        this.result = result;
        this.error = unwrap(throwable);
        this.endNanos = System.nanoTime();
        AnthropicAttributes.recordCompletion(asyncContext, this::record);
    }

    public void record(SpanEventRecorder recorder) {
        recorder.recordServiceType(AnthropicConstants.ANTHROPIC_INTERNAL);
        recorder.recordApi(AnthropicCompletionMethodDescriptor.ASYNC);
        call.record(recorder, error == null ? AnthropicConstants.STATUS_COMPLETED : AnthropicConstants.STATUS_ERROR, error);
        recorder.recordAttribute(AnnotationKey.GEN_AI_CLIENT_OPERATION_DURATION, AnthropicAttributes.toSeconds(endNanos - startNanos));
        if (error != null) {
            recorder.recordException(markError, error);
        } else {
            AnthropicAttributes.recordResponse(recorder, result);
        }
    }

    private static Throwable unwrap(Throwable throwable) {
        if (throwable instanceof CompletionException && throwable.getCause() != null) {
            return throwable.getCause();
        }
        return throwable;
    }
}
