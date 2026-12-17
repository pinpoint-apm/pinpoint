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

import com.anthropic.core.ObjectMappers;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.common.profiler.trace.TraceMetadataRegistrar;
import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.navercorp.pinpoint.common.trace.AnnotationKeyFactory;
import com.navercorp.pinpoint.common.trace.AnnotationKeyLocator;
import com.navercorp.pinpoint.common.trace.ServiceTypeFactory;
import com.navercorp.pinpoint.common.trace.ServiceTypeLocator;
import kotlin.jvm.functions.Function1;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The event that completes a stream or an async call records the end point and the destination of its request event.
 */
public class AnthropicCallTest {
    private static final URI GATEWAY = URI.create("https://llm-gateway.example.com:8443/anthropic");
    private static final URI ANTHROPIC = URI.create("https://api.anthropic.com");

    @BeforeAll
    public static void registerTraceMetadata() {
        // AnthropicConstants reads its service types and annotation keys from these registries (type-provider.yml)
        final ServiceTypeLocator serviceTypes = mock(ServiceTypeLocator.class);
        when(serviceTypes.findServiceTypeByName("ANTHROPIC")).thenReturn(ServiceTypeFactory.of(3200, "ANTHROPIC"));
        when(serviceTypes.findServiceTypeByName("ANTHROPIC_INTERNAL")).thenReturn(ServiceTypeFactory.of(3201, "ANTHROPIC_INTERNAL", "ANTHROPIC"));
        TraceMetadataRegistrar.registerServiceTypes(serviceTypes);
        final AnnotationKeyLocator annotationKeys = mock(AnnotationKeyLocator.class);
        when(annotationKeys.findAnnotationKey(430)).thenReturn(AnnotationKeyFactory.of(430, "anthropic.response.tool_use"));
        when(annotationKeys.findAnnotationKey(431)).thenReturn(AnnotationKeyFactory.of(431, "anthropic.stream.events"));
        TraceMetadataRegistrar.registerAnnotationKeys(annotationKeys);
    }

    @Test
    public void asyncCompletionEvent() {
        final AsyncMessageCallback callback = new AsyncMessageCallback(null, System.nanoTime(), false,
                new AnthropicCall("claude-sonnet-5-5", GATEWAY, false));
        callback.accept(null, null);
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        callback.record(recorder);

        verify(recorder).recordServiceType(AnthropicConstants.ANTHROPIC_INTERNAL);
        verify(recorder).recordEndPoint("llm-gateway.example.com:8443");
        verify(recorder).recordDestinationId("llm-gateway.example.com");
    }

    @Test
    public void streamCompletionEvent() {
        final AnthropicStreamState state = new AnthropicStreamState(null, System.nanoTime(), false,
                new AnthropicCall("claude-haiku-5-5", ANTHROPIC, true));
        state.onClose();
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        state.record(recorder);

        verify(recorder).recordServiceType(AnthropicConstants.ANTHROPIC_INTERNAL);
        verify(recorder).recordEndPoint("api.anthropic.com");
        verify(recorder).recordDestinationId("api.anthropic.com");
    }

    @Test
    public void unknownBaseUrl() {
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        new AnthropicCall("claude-haiku-5-5", null, false).record(recorder, AnthropicConstants.STATUS_COMPLETED, null);

        verify(recorder, never()).recordEndPoint(any());
        verify(recorder, never()).recordDestinationId(any());
    }

    @Test
    public void asyncFailureEvent() {
        final IllegalStateException failure = new IllegalStateException("boom");
        final AsyncMessageCallback callback = new AsyncMessageCallback(null, System.nanoTime(), true,
                new AnthropicCall("claude-sonnet-5-5", ANTHROPIC, false));
        // a dependent stage reports the failure of the call wrapped in a CompletionException
        callback.accept(null, new CompletionException(failure));
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        callback.record(recorder);

        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, AnthropicConstants.STATUS_ERROR);
        verify(recorder).recordAttribute(AnnotationKey.ERROR_TYPE, IllegalStateException.class.getName());
        verify(recorder).recordException(true, failure);
    }

    /**
     * The SDK cannot map a event of the stream: the stream completes, and the application gets the SDK's exception
     * unchanged.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void transformFailureIsRethrownUnchanged() {
        final AsyncContext asyncContext = mock(AsyncContext.class);
        final AnthropicStreamState state = new AnthropicStreamState(asyncContext, System.nanoTime(), false,
                new AnthropicCall("claude-haiku-5-5", ANTHROPIC, true));
        final RuntimeException sdkFailure = new RuntimeException("invalid event");
        final Function1 failing = input -> {
            throw sdkFailure;
        };
        final EventObservingTransform transform = new EventObservingTransform(failing, state);

        assertSame(sdkFailure, assertThrows(RuntimeException.class, () -> transform.invoke("event")));
        assertTrue(state.isCompleted());
    }

    @Test
    public void toSeconds() {
        // seconds to the millisecond: the server reads gen_ai.client.operation.duration back in milliseconds
        assertEquals(1.234d, AnthropicAttributes.toSeconds(1_234_567_890L));
        assertEquals(0d, AnthropicAttributes.toSeconds(-5L));
    }

    /**
     * What the SDK throws while it reads the stream (an I/O failure, an SSE error event) fails the call, and reaches
     * the caller as it is.
     */
    @Test
    public void streamReadFailureFailsTheCall() {
        final AnthropicStreamState state = new AnthropicStreamState(null, System.nanoTime(), true,
                new AnthropicCall("claude-haiku-5-5", ANTHROPIC, true));
        final IOException readFailure = new IOException("connection reset");
        final FakeStreamResponse source = new FakeStreamResponse(Arrays.<Object>asList("event-1", "event-2"), readFailure);
        final FailureObservingStreamResponse observed = new FailureObservingStreamResponse(source, state);
        final List<Object> read = new ArrayList<>();

        assertSame(readFailure, assertThrows(IOException.class, () -> observed.stream().forEach(read::add)));

        assertEquals(Arrays.<Object>asList("event-1", "event-2"), read);
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);
        state.record(recorder);
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, AnthropicConstants.STATUS_ERROR);
        verify(recorder).recordAttribute(AnnotationKey.ERROR_TYPE, IOException.class.getName());
        verify(recorder).recordException(true, readFailure);
    }

    /**
     * A stream read to its end completes the call, though message_stop never came and the caller does not close the
     * stream.
     */
    @Test
    public void streamEndCompletesTheCall() throws IOException {
        final AnthropicStreamState state = new AnthropicStreamState(null, System.nanoTime(), false,
                new AnthropicCall("claude-haiku-5-5", ANTHROPIC, true));
        final Object messageDelta = ObjectMappers.jsonMapper().readValue("{\"type\":\"message_delta\","
                + "\"delta\":{\"stop_reason\":\"end_turn\",\"stop_sequence\":null},\"usage\":{\"output_tokens\":5}}",
                RawMessageStreamEvent.class);
        final FakeStreamResponse source = new FakeStreamResponse(Arrays.asList(messageDelta), null);

        new FailureObservingStreamResponse(source, state).stream().forEach(state::onEvent);

        assertTrue(state.isCompleted());
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);
        state.record(recorder);
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, AnthropicConstants.STATUS_COMPLETED);
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_RESPONSE_FINISH_REASONS, "end_turn");
    }

    /**
     * An exception of the caller's code that consumes the stream is not the call's, and closing goes to the source.
     */
    @Test
    public void streamConsumerFailureIsNotTheCalls() {
        final AnthropicStreamState state = new AnthropicStreamState(null, System.nanoTime(), true,
                new AnthropicCall("claude-haiku-5-5", ANTHROPIC, true));
        final FakeStreamResponse source = new FakeStreamResponse(Arrays.<Object>asList("event-1", "event-2"), null);
        final FailureObservingStreamResponse observed = new FailureObservingStreamResponse(source, state);
        final RuntimeException consumerFailure = new RuntimeException("caller");
        final Stream<Object> stream = observed.stream();

        assertSame(consumerFailure, assertThrows(RuntimeException.class, () -> stream.forEach(event -> {
            throw consumerFailure;
        })));

        assertFalse(state.isCompleted());
        stream.close();
        assertTrue(source.streamClosed);
        observed.close();
        assertTrue(source.closed);
    }

    /** The SDK's stream: its elements, then the failure of reading the next one. */
    private static final class FakeStreamResponse implements StreamResponse<Object> {
        private final List<Object> elements;
        private final Throwable readFailure;
        private boolean streamClosed;
        private boolean closed;

        private FakeStreamResponse(List<Object> elements, Throwable readFailure) {
            this.elements = elements;
            this.readFailure = readFailure;
        }

        @Override
        public Stream<Object> stream() {
            final Iterator<Object> iterator = elements.iterator();
            final Iterator<Object> failing = new Iterator<Object>() {
                @Override
                public boolean hasNext() {
                    if (iterator.hasNext()) {
                        return true;
                    }
                    if (readFailure != null) {
                        // undeclared, as the SDK's Kotlin code throws an IOException
                        throw FakeStreamResponse.<RuntimeException>sneakyThrow(readFailure);
                    }
                    return false;
                }

                @Override
                public Object next() {
                    return iterator.next();
                }
            };
            return StreamSupport.stream(Spliterators.spliteratorUnknownSize(failing, Spliterator.ORDERED), false)
                    .onClose(() -> streamClosed = true);
        }

        @Override
        public void close() {
            closed = true;
        }

        @SuppressWarnings("unchecked")
        private static <T extends Throwable> T sneakyThrow(Throwable th) throws T {
            throw (T) th;
        }
    }
}
