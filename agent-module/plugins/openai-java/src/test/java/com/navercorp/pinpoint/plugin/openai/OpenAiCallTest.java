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

import com.navercorp.pinpoint.common.trace.AnnotationKey;
import com.openai.core.ObjectMappers;
import com.openai.core.http.StreamResponse;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.SpanEventRecorder;
import com.navercorp.pinpoint.common.profiler.trace.TraceMetadataRegistrar;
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
public class OpenAiCallTest {
    private static final URI AZURE = URI.create("https://my-resource.openai.azure.com:8443/openai/deployments/gpt-4o");
    private static final URI OPENAI = URI.create("https://api.openai.com/v1");

    @BeforeAll
    public static void registerTraceMetadata() {
        // OpenAiConstants reads its service types and annotation keys from these registries (type-provider.yml)
        final ServiceTypeLocator serviceTypes = mock(ServiceTypeLocator.class);
        when(serviceTypes.findServiceTypeByName("OPENAI")).thenReturn(ServiceTypeFactory.of(3100, "OPENAI"));
        when(serviceTypes.findServiceTypeByName("OPENAI_INTERNAL")).thenReturn(ServiceTypeFactory.of(3101, "OPENAI_INTERNAL", "OPENAI"));
        TraceMetadataRegistrar.registerServiceTypes(serviceTypes);
        final AnnotationKeyLocator annotationKeys = mock(AnnotationKeyLocator.class);
        when(annotationKeys.findAnnotationKey(428)).thenReturn(AnnotationKeyFactory.of(428, "openai.response.tool_calls"));
        when(annotationKeys.findAnnotationKey(429)).thenReturn(AnnotationKeyFactory.of(429, "openai.stream.chunks"));
        TraceMetadataRegistrar.registerAnnotationKeys(annotationKeys);
    }

    @Test
    public void asyncCompletionEvent() {
        final AsyncChatCompletionCallback callback = new AsyncChatCompletionCallback(null, System.nanoTime(), false,
                new OpenAiCall("gpt-4o", AZURE, false));
        callback.accept(null, null);
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        callback.record(recorder);

        verify(recorder).recordServiceType(OpenAiConstants.OPENAI_INTERNAL);
        verify(recorder).recordEndPoint("my-resource.openai.azure.com:8443");
        verify(recorder).recordDestinationId("my-resource.openai.azure.com");
    }

    @Test
    public void streamCompletionEvent() {
        final OpenAiStreamState state = new OpenAiStreamState(null, System.nanoTime(), true, 1, false,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        state.onClose();
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        state.record(recorder);

        verify(recorder).recordServiceType(OpenAiConstants.OPENAI_INTERNAL);
        verify(recorder).recordEndPoint("api.openai.com");
        verify(recorder).recordDestinationId("api.openai.com");
    }

    /**
     * A provider may leave the model and the id out of some chunks: they are taken from the first chunk that has them.
     */
    @Test
    public void streamModelAndIdFromTheChunkThatHasThem() throws IOException {
        final OpenAiStreamState state = new OpenAiStreamState(null, System.nanoTime(), true, 1, false,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        state.onChunk(chunk("{\"object\":\"chat.completion.chunk\",\"created\":1,\"choices\":[]}"));
        state.onChunk(chunk("{\"id\":\"chatcmpl-1\",\"object\":\"chat.completion.chunk\",\"created\":1,"
                + "\"model\":\"gpt-4o-mini-2024-07-18\",\"choices\":[]}"));
        state.onClose();
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        state.record(recorder);

        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_RESPONSE_MODEL, "gpt-4o-mini-2024-07-18");
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_RESPONSE_ID, "chatcmpl-1");
    }

    private static ChatCompletionChunk chunk(String json) throws IOException {
        return ObjectMappers.jsonMapper().readValue(json, ChatCompletionChunk.class);
    }

    private static final String CONTENT = "{\"index\":0,\"delta\":{\"content\":\"a\"},\"finish_reason\":null}";
    private static final String STOP = "{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}";

    private static ChatCompletionChunk chunk(String choices, String usage) throws IOException {
        return chunk("{\"id\":\"chatcmpl-1\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"gpt-4o-mini\","
                + "\"choices\":[" + choices + "],\"usage\":" + usage + "}");
    }

    private static String usage(int completionTokens) {
        return "{\"prompt_tokens\":3,\"completion_tokens\":" + completionTokens + ",\"total_tokens\":" + (3 + completionTokens) + "}";
    }

    /**
     * A stream read to its end completes the call, though the usage chunk that was asked for never came and the
     * caller does not close the stream.
     */
    @Test
    public void streamEndCompletesTheCall() throws IOException {
        final OpenAiStreamState state = new OpenAiStreamState(null, System.nanoTime(), true, 1, false,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        final FakeStreamResponse source = new FakeStreamResponse(
                Arrays.<Object>asList(chunk(CONTENT, "null"), chunk(STOP, "null")), null);

        new FailureObservingStreamResponse(source, state).stream().forEach(state::onChunk);

        assertTrue(state.isCompleted());
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);
        state.record(recorder);
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, OpenAiConstants.STATUS_COMPLETED);
        verify(recorder).recordAttribute(OpenAiConstants.STREAM_CHUNKS, 2);
    }

    /**
     * A server that sends a running usage on every chunk (vLLM's continuous_usage_stats): the call ends on the usage
     * chunk that has no choices, with its counts, and not on the first chunk.
     */
    @Test
    public void streamUsageOnEveryChunk() throws IOException {
        final OpenAiStreamState state = new OpenAiStreamState(null, System.nanoTime(), true, 1, false,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        state.onChunk(chunk(CONTENT, usage(1)));
        assertFalse(state.isCompleted());
        state.onChunk(chunk(STOP, usage(2)));
        assertFalse(state.isCompleted());
        state.onChunk(chunk("", usage(2)));
        assertTrue(state.isCompleted());
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        state.record(recorder);

        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, OpenAiConstants.STATUS_COMPLETED);
        verify(recorder).recordAttribute(OpenAiConstants.STREAM_CHUNKS, 3);
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_USAGE_OUTPUT_TOKENS, 2L);
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_RESPONSE_FINISH_REASONS, "stop");
    }

    /** A running usage does not make a stream that the caller closes before its end a completed one. */
    @Test
    public void streamClosedEarlyWithRunningUsage() throws IOException {
        final OpenAiStreamState state = new OpenAiStreamState(null, System.nanoTime(), true, 1, false,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        state.onChunk(chunk(CONTENT, usage(1)));
        state.onClose();
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        state.record(recorder);

        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, OpenAiConstants.STATUS_CLOSED);
    }

    @Test
    public void unknownBaseUrl() {
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        new OpenAiCall("gpt-4o-mini", null, false).record(recorder, OpenAiConstants.STATUS_COMPLETED, null);

        verify(recorder, never()).recordEndPoint(any());
        verify(recorder, never()).recordDestinationId(any());
    }

    @Test
    public void asyncFailureEvent() {
        final IllegalStateException failure = new IllegalStateException("boom");
        final AsyncChatCompletionCallback callback = new AsyncChatCompletionCallback(null, System.nanoTime(), true,
                new OpenAiCall("gpt-4o", OPENAI, false));
        // a dependent stage reports the failure of the call wrapped in a CompletionException
        callback.accept(null, new CompletionException(failure));
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);

        callback.record(recorder);

        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, OpenAiConstants.STATUS_ERROR);
        verify(recorder).recordAttribute(AnnotationKey.ERROR_TYPE, IllegalStateException.class.getName());
        verify(recorder).recordException(true, failure);
    }

    /**
     * The SDK cannot map a chunk of the stream: the stream completes, and the application gets the SDK's exception
     * unchanged.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void transformFailureIsRethrownUnchanged() {
        final AsyncContext asyncContext = mock(AsyncContext.class);
        final OpenAiStreamState state = new OpenAiStreamState(asyncContext, System.nanoTime(), true, 1, false,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        final RuntimeException sdkFailure = new RuntimeException("invalid chunk");
        final Function1 failing = input -> {
            throw sdkFailure;
        };
        final ChunkObservingTransform transform = new ChunkObservingTransform(failing, state);

        assertSame(sdkFailure, assertThrows(RuntimeException.class, () -> transform.invoke("chunk")));
        assertTrue(state.isCompleted());
    }

    @Test
    public void toSeconds() {
        // seconds to the millisecond: the server reads gen_ai.client.operation.duration back in milliseconds
        assertEquals(1.234d, OpenAiAttributes.toSeconds(1_234_567_890L));
        assertEquals(0d, OpenAiAttributes.toSeconds(-5L));
    }

    /**
     * What the SDK throws while it reads the stream (an I/O failure, an SSE error event) fails the call, and reaches
     * the caller as it is.
     */
    @Test
    public void streamReadFailureFailsTheCall() {
        final OpenAiStreamState state = new OpenAiStreamState(null, System.nanoTime(), true, 1, true,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        final IOException readFailure = new IOException("connection reset");
        final FakeStreamResponse source = new FakeStreamResponse(Arrays.<Object>asList("chunk-1", "chunk-2"), readFailure);
        final FailureObservingStreamResponse observed = new FailureObservingStreamResponse(source, state);
        final List<Object> read = new ArrayList<>();

        assertSame(readFailure, assertThrows(IOException.class, () -> observed.stream().forEach(read::add)));

        assertEquals(Arrays.<Object>asList("chunk-1", "chunk-2"), read);
        final SpanEventRecorder recorder = mock(SpanEventRecorder.class);
        state.record(recorder);
        verify(recorder).recordAttribute(AnnotationKey.GEN_AI_STATUS, OpenAiConstants.STATUS_ERROR);
        verify(recorder).recordAttribute(AnnotationKey.ERROR_TYPE, IOException.class.getName());
        verify(recorder).recordException(true, readFailure);
    }

    /**
     * An exception of the caller's code that consumes the stream is not the call's, and closing goes to the source.
     */
    @Test
    public void streamConsumerFailureIsNotTheCalls() {
        final OpenAiStreamState state = new OpenAiStreamState(null, System.nanoTime(), true, 1, true,
                new OpenAiCall("gpt-4o-mini", OPENAI, true));
        final FakeStreamResponse source = new FakeStreamResponse(Arrays.<Object>asList("chunk-1", "chunk-2"), null);
        final FailureObservingStreamResponse observed = new FailureObservingStreamResponse(source, state);
        final RuntimeException consumerFailure = new RuntimeException("caller");
        final Stream<Object> stream = observed.stream();

        assertSame(consumerFailure, assertThrows(RuntimeException.class, () -> stream.forEach(chunk -> {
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
