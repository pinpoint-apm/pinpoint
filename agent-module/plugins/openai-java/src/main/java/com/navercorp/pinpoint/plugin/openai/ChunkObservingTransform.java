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

import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import kotlin.jvm.functions.Function1;

/**
 * Replaces the {@code $transform} of the outermost StreamResponse wrapper, so every element the
 * caller receives (a ChatCompletionChunk) passes through {@link OpenAiStreamState#onChunk}.
 * Exceptions from the original transform (JSON mapping or validation errors on a chunk) are recorded and
 * rethrown unchanged. I/O failures and SSE error events are thrown by the SDK's SSE reader before this
 * transform runs, so they never reach it: {@link FailureObservingStreamResponse} observes them.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class ChunkObservingTransform implements Function1<Object, Object> {
    private static final PluginLogger logger = PluginLogManager.getLogger(ChunkObservingTransform.class);

    private final Function1 delegate;
    private final OpenAiStreamState state;

    public ChunkObservingTransform(Function1 delegate, OpenAiStreamState state) {
        this.delegate = delegate;
        this.state = state;
    }

    @Override
    public Object invoke(Object input) {
        final Object output;
        try {
            output = delegate.invoke(input);
        } catch (Throwable th) {
            state.onError(th);
            // rethrown as it is: the SDK's Kotlin code throws checked exceptions undeclared
            throw th;
        }
        try {
            state.onChunk(output);
        } catch (Throwable th) {
            if (logger.isDebugEnabled()) {
                logger.debug("onChunk failed: {}", th.toString());
            }
        }
        return output;
    }
}
