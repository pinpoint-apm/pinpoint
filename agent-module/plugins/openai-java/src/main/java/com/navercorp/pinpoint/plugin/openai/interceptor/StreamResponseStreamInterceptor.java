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

package com.navercorp.pinpoint.plugin.openai.interceptor;

import com.navercorp.pinpoint.bootstrap.interceptor.AroundInterceptor;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.plugin.openai.ChunkObservingTransform;
import com.navercorp.pinpoint.plugin.openai.FailureObservingStreamResponse;
import com.navercorp.pinpoint.plugin.openai.OpenAiStreamState;
import com.navercorp.pinpoint.plugin.openai.StreamSourceGetter;
import com.navercorp.pinpoint.plugin.openai.StreamSourceSetter;
import com.navercorp.pinpoint.plugin.openai.StreamTransformGetter;
import com.navercorp.pinpoint.plugin.openai.StreamTransformSetter;
import com.openai.core.http.StreamResponse;
import kotlin.jvm.functions.Function1;

/**
 * StreamResponseKt$map$1.stream(): before the wrapper reads its captured fields, swap {@code $transform} for
 * a chunk-observing transform, and {@code $this_map}, the stream it maps, for one that observes what the SDK
 * throws while it reads the stream. Only the wrapper that carries an OpenAiStreamState (the object returned to
 * the caller) is touched; inner wrappers in the same chain are left alone.
 */
public class StreamResponseStreamInterceptor implements AroundInterceptor {
    private final PluginLogger logger = PluginLogManager.getLogger(getClass());

    @Override
    public void before(Object target, Object[] args) {
        final OpenAiStreamState state = OpenAiStreamState.of(target);
        if (state == null || state.isCompleted()) {
            return;
        }
        try {
            installTransform(target, state);
        } catch (Throwable th) {
            logger.warn("Failed to install chunk observer. Caused:{}", th.getMessage(), th);
        }
        try {
            installSource(target, state);
        } catch (Throwable th) {
            logger.warn("Failed to install stream failure observer. Caused:{}", th.getMessage(), th);
        }
    }

    @SuppressWarnings("rawtypes")
    private static void installTransform(Object target, OpenAiStreamState state) {
        if (!(target instanceof StreamTransformGetter) || !(target instanceof StreamTransformSetter)) {
            return;
        }
        final Function1 current = ((StreamTransformGetter) target)._$PINPOINT$_getOpenAiTransform();
        if (current == null || current instanceof ChunkObservingTransform) {
            return;
        }
        ((StreamTransformSetter) target)._$PINPOINT$_setOpenAiTransform(new ChunkObservingTransform(current, state));
    }

    /** What the SDK throws while it reads the stream is thrown under {@code $transform}: observed on the stream it maps. */
    @SuppressWarnings("rawtypes")
    private static void installSource(Object target, OpenAiStreamState state) {
        if (!(target instanceof StreamSourceGetter) || !(target instanceof StreamSourceSetter)) {
            return;
        }
        final StreamResponse current = ((StreamSourceGetter) target)._$PINPOINT$_getOpenAiStreamSource();
        if (current == null || current instanceof FailureObservingStreamResponse) {
            return;
        }
        ((StreamSourceSetter) target)._$PINPOINT$_setOpenAiStreamSource(new FailureObservingStreamResponse(current, state));
    }

    @Override
    public void after(Object target, Object[] args, Object result, Throwable throwable) {
    }
}
