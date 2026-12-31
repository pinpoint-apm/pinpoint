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

package com.navercorp.pinpoint.plugin.anthropic.interceptor;

import com.anthropic.core.http.StreamResponse;
import com.navercorp.pinpoint.bootstrap.interceptor.AroundInterceptor;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogManager;
import com.navercorp.pinpoint.bootstrap.logging.PluginLogger;
import com.navercorp.pinpoint.plugin.anthropic.AnthropicStreamState;
import com.navercorp.pinpoint.plugin.anthropic.EventObservingTransform;
import com.navercorp.pinpoint.plugin.anthropic.FailureObservingStreamResponse;
import com.navercorp.pinpoint.plugin.anthropic.StreamSourceGetter;
import com.navercorp.pinpoint.plugin.anthropic.StreamSourceSetter;
import com.navercorp.pinpoint.plugin.anthropic.StreamTransformGetter;
import com.navercorp.pinpoint.plugin.anthropic.StreamTransformSetter;
import kotlin.jvm.functions.Function1;

/**
 * StreamResponseKt$map$1.stream(): before the wrapper reads its captured fields, swap {@code $transform} for
 * an event-observing transform, and {@code $this_map}, the stream it maps, for one that observes what the SDK
 * throws while it reads the stream. Only the wrapper that carries an AnthropicStreamState (the object returned to
 * the caller) is touched; inner wrappers in the same chain are left alone.
 */
public class StreamResponseStreamInterceptor implements AroundInterceptor {
    private final PluginLogger logger = PluginLogManager.getLogger(getClass());

    @Override
    public void before(Object target, Object[] args) {
        final AnthropicStreamState state = AnthropicStreamState.of(target);
        if (state == null || state.isCompleted()) {
            return;
        }
        try {
            installTransform(target, state);
        } catch (Throwable th) {
            logger.warn("Failed to install stream event observer. Caused:{}", th.getMessage(), th);
        }
        try {
            installSource(target, state);
        } catch (Throwable th) {
            logger.warn("Failed to install stream failure observer. Caused:{}", th.getMessage(), th);
        }
    }

    @SuppressWarnings("rawtypes")
    private static void installTransform(Object target, AnthropicStreamState state) {
        if (!(target instanceof StreamTransformGetter) || !(target instanceof StreamTransformSetter)) {
            return;
        }
        final Function1 current = ((StreamTransformGetter) target)._$PINPOINT$_getAnthropicTransform();
        if (current == null || current instanceof EventObservingTransform) {
            return;
        }
        ((StreamTransformSetter) target)._$PINPOINT$_setAnthropicTransform(new EventObservingTransform(current, state));
    }

    /** What the SDK throws while it reads the stream is thrown under {@code $transform}: observed on the stream it maps. */
    @SuppressWarnings("rawtypes")
    private static void installSource(Object target, AnthropicStreamState state) {
        if (!(target instanceof StreamSourceGetter) || !(target instanceof StreamSourceSetter)) {
            return;
        }
        final StreamResponse current = ((StreamSourceGetter) target)._$PINPOINT$_getAnthropicStreamSource();
        if (current == null || current instanceof FailureObservingStreamResponse) {
            return;
        }
        ((StreamSourceSetter) target)._$PINPOINT$_setAnthropicStreamSource(new FailureObservingStreamResponse(current, state));
    }

    @Override
    public void after(Object target, Object[] args, Object result, Throwable throwable) {
    }
}
