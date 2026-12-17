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

package com.navercorp.pinpoint.it.plugin.anthropic;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.Tool;
import com.navercorp.pinpoint.bootstrap.plugin.test.ExpectedAnnotation;
import com.navercorp.pinpoint.bootstrap.plugin.test.ExpectedTrace;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.navercorp.pinpoint.bootstrap.plugin.test.Expectations.annotation;
import static com.navercorp.pinpoint.bootstrap.plugin.test.Expectations.anyAnnotationValue;
import static com.navercorp.pinpoint.bootstrap.plugin.test.Expectations.async;
import static com.navercorp.pinpoint.bootstrap.plugin.test.Expectations.event;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the anthropic-java plugin against the real SDK (OkHttp client) and a local mock server.
 * Only SDK API that exists unchanged in 2.0.0 - 3.x is used, because the class is compiled once and run
 * against every version in {@code @Dependency}; temperature, which 3.0.0 removed, is set reflectively.
 */
public abstract class AnthropicJavaITBase {
    // Known issue: AsyncContext has no way yet to record a single event under the request from plugin code, so the
    // completion event of a stream or an asynchronous call is not recorded. Enable these tests again with it.
    static final String COMPLETION_EVENT_KNOWN_ISSUE = "completion events of streams and async calls are not recorded yet";

    private static final String ANTHROPIC = "ANTHROPIC";
    private static final String ANTHROPIC_INTERNAL = "ANTHROPIC_INTERNAL";
    private static final String ASYNC = "ASYNC";
    private static final String ASYNC_INVOCATION = "Asynchronous Invocation";
    private static final String STREAM_API = "Anthropic Messages Stream";
    private static final String ASYNC_RESULT_API = "Anthropic Messages Async Result";

    private static final String PROVIDER_NAME = "gen_ai.provider.name";
    private static final String OPERATION_NAME = "gen_ai.operation.name";
    private static final String REQUEST_MODEL = "gen_ai.request.model";
    private static final String REQUEST_STREAM = "gen_ai.request.stream";
    private static final String RESPONSE_MODEL = "gen_ai.response.model";
    private static final String INPUT_TOKENS = "gen_ai.usage.input_tokens";
    private static final String OUTPUT_TOKENS = "gen_ai.usage.output_tokens";
    private static final String CACHE_READ_TOKENS = "gen_ai.usage.cache_read.input_tokens";
    private static final String CACHE_WRITE_TOKENS = "gen_ai.usage.cache_write.input_tokens";
    private static final String FINISH_REASONS = "gen_ai.response.finish_reasons";
    private static final String REQUEST_PARAMS = "gen_ai.request.params";
    private static final String RESPONSE_ID = "gen_ai.response.id";
    private static final String TIME_TO_FIRST_CHUNK = "gen_ai.response.time_to_first_chunk";
    private static final String OPERATION_DURATION = "gen_ai.client.operation.duration";
    private static final String STATUS = "gen_ai.status";
    private static final String ERROR_TYPE = "error.type";
    private static final String TOOL_USE = "anthropic.response.tool_use";
    private static final String EVENTS = "anthropic.stream.events";
    private static final String EXCEPTION_CHAIN_ID = "ExceptionChainId";

    private static final String PROVIDER = "anthropic";
    private static final String OPERATION = "chat";

    private static final String SERVICE_IMPL = "com.anthropic.services.blocking.MessageServiceImpl";
    private static final String SERVICE_ASYNC_IMPL = "com.anthropic.services.async.MessageServiceAsyncImpl";
    private static final String CREATE_PARAMS = "com.anthropic.models.messages.MessageCreateParams";
    private static final String REQUEST_OPTIONS = "com.anthropic.core.RequestOptions";
    private static final String HTTP_REQUEST = "com.anthropic.core.http.HttpRequest";
    private static final String OKHTTP_HTTP_CLIENT = "com.anthropic.client.okhttp.OkHttpClient";
    private static final String STREAM_RESPONSE_MAP = "com.anthropic.core.http.StreamResponseKt$map$1";
    private static final String STREAM_STATE_ACCESSOR = "com.navercorp.pinpoint.plugin.anthropic.AnthropicStreamStateAccessor";

    private static final String MODEL = "claude-sonnet-4-5";
    private static final String GATEWAY_MODEL = "claude-haiku-4-5";
    private static final String GATEWAY_HOST = "llm-gateway.example.com";
    private static final String GATEWAY_HOST_AND_PORT = GATEWAY_HOST + ":8443";
    private static final long MAX_TOKENS = 256L;

    private static MockAnthropicServer server;

    private final List<AnthropicClient> clients = new ArrayList<>();

    @BeforeAll
    public static void beforeAll() throws Exception {
        server = MockAnthropicServer.start();
    }

    @AfterAll
    public static void afterAll() {
        if (server != null) {
            server.close();
        }
    }

    @AfterEach
    public void closeClients() {
        for (AnthropicClient client : clients) {
            client.close();
        }
        clients.clear();
    }

    @Test
    public void create() throws Exception {
        final AnthropicClient client = newClient();
        final MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(2048L)
                .addUserMessage("What is the weather in Seoul?")
                .enabledThinking(1024L)
                .addTool(tool("get_weather"))
                .addTool(tool("get_time"))
                .addTool(tool("get_news"));
        final boolean sampling = setTemperature(builder, 0.2);

        final Message message = client.messages().create(builder.build());
        assertEquals(MockAnthropicServer.MESSAGE_ID, message.id());

        final String params = "stream=false" + (sampling ? ", temperature=0.2" : "")
                + ", max_tokens=2048, thinking=enabled(budget_tokens=1024), tools=3";
        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(event(ANTHROPIC, serviceMethod(SERVICE_IMPL, "create"), null, server.hostAndPort(), server.host(),
                annotation(REQUEST_MODEL, MODEL),
                annotation(REQUEST_PARAMS, params),
                // the call, recorded on this event since it ends here
                annotation(PROVIDER_NAME, PROVIDER),
                annotation(OPERATION_NAME, OPERATION),
                annotation(STATUS, "completed"),
                annotation(RESPONSE_MODEL, MODEL + MockAnthropicServer.RESPONSE_MODEL_SUFFIX),
                annotation(RESPONSE_ID, MockAnthropicServer.MESSAGE_ID),
                annotation(FINISH_REASONS, "tool_use"),
                annotation(TOOL_USE, 2),
                // 321 input + 128 cache read + 64 cache creation
                annotation(INPUT_TOKENS, 513L),
                annotation(OUTPUT_TOKENS, 45L),
                annotation(CACHE_READ_TOKENS, 128L),
                annotation(CACHE_WRITE_TOKENS, 64L)));
        verifier.verifyTraceCount(0);
    }

    @Test
    public void createError() throws Exception {
        final AnthropicClient client = newClient();
        final MessageCreateParams params = params(MockAnthropicServer.MODEL_RATE_LIMITED);

        final RateLimitException error = assertThrows(RateLimitException.class, () -> client.messages().create(params));

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(event(ANTHROPIC, serviceMethod(SERVICE_IMPL, "create"), error, null, server.hostAndPort(), server.host(),
                annotation(REQUEST_MODEL, MockAnthropicServer.MODEL_RATE_LIMITED),
                annotation(REQUEST_PARAMS, "stream=false, max_tokens=" + MAX_TOKENS),
                annotation(PROVIDER_NAME, PROVIDER),
                annotation(OPERATION_NAME, OPERATION),
                annotation(STATUS, "error"),
                annotation(ERROR_TYPE, error.getClass().getName()),
                // added by the agent's exception trace (profiler.exceptiontrace.enable=true in the default profile)
                annotation(EXCEPTION_CHAIN_ID, anyAnnotationValue())));
        verifier.verifyTraceCount(0);
    }

    /**
     * Consumed with count() and never closed: completion is recorded on message_stop. The ping between the events is
     * dropped by the SDK and not counted.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingWithoutClose() throws Exception {
        final AnthropicClient client = newClient();
        final StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(params(MODEL));
        assertStreamWrapper(stream, false);

        assertEquals(MockAnthropicServer.STREAM_EVENTS, stream.stream().count());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(ANTHROPIC, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MODEL),
                        annotation(REQUEST_PARAMS, "stream=true, max_tokens=" + MAX_TOKENS)),
                event(ANTHROPIC_INTERNAL, STREAM_API, null, server.hostAndPort(), server.host(), streamCompletion("completed", null, MockAnthropicServer.STREAM_EVENTS, true, MODEL,
                        annotation(FINISH_REASONS, "end_turn"),
                        // message_start: 210 input + 100 cache read; message_delta: 37 output
                        annotation(INPUT_TOKENS, 310L),
                        annotation(OUTPUT_TOKENS, 37L),
                        annotation(CACHE_READ_TOKENS, 100L))));

        // closing after completion records nothing more
        stream.close();
        verifier.verifyTraceCount(0);
    }

    /**
     * A tool_use block, and a message_delta whose cumulative input and cache counts supersede those of message_start.
     * Try-with-resources: the close() after message_stop is a no-op.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingWithToolUse() throws Exception {
        final AnthropicClient client = newClient();
        long events;
        try (StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(params(MockAnthropicServer.MODEL_STREAM_TOOL_USE))) {
            events = stream.stream().count();
        }
        assertEquals(MockAnthropicServer.STREAM_TOOL_USE_EVENTS, events);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(ANTHROPIC, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MockAnthropicServer.MODEL_STREAM_TOOL_USE),
                        annotation(REQUEST_PARAMS, "stream=true, max_tokens=" + MAX_TOKENS)),
                event(ANTHROPIC_INTERNAL, STREAM_API, null, server.hostAndPort(), server.host(), streamCompletion("completed", null, MockAnthropicServer.STREAM_TOOL_USE_EVENTS, true,
                        MockAnthropicServer.MODEL_STREAM_TOOL_USE,
                        annotation(FINISH_REASONS, "tool_use"),
                        annotation(TOOL_USE, 1),
                        // message_delta: 220 input + 100 cache read, 52 output
                        annotation(INPUT_TOKENS, 320L),
                        annotation(OUTPUT_TOKENS, 52L),
                        annotation(CACHE_READ_TOKENS, 100L))));
        verifier.verifyTraceCount(0);
    }

    /**
     * The caller stops after message_start and content_block_start and closes the stream: status=closed, no time to
     * first token, and the input tokens of message_start without output tokens.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingClosedEarly() throws Exception {
        final AnthropicClient client = newClient();
        try (StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(params(MODEL))) {
            final Iterator<RawMessageStreamEvent> iterator = stream.stream().iterator();
            iterator.next();
            iterator.next();
        }

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(ANTHROPIC, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MODEL),
                        annotation(REQUEST_PARAMS, "stream=true, max_tokens=" + MAX_TOKENS)),
                event(ANTHROPIC_INTERNAL, STREAM_API, null, server.hostAndPort(), server.host(), streamCompletion("closed", null, 2, false, MODEL,
                        annotation(INPUT_TOKENS, 310L),
                        annotation(CACHE_READ_TOKENS, 100L))));
        verifier.verifyTraceCount(0);
    }

    /**
     * responseValidation=true wraps the stream twice (validate() around the JSON mapping): the outer wrapper is the
     * one observed. The gateway base URL (routed to the mock server through an HTTP proxy) becomes the destination.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingWithResponseValidationAndGatewayBaseUrl() throws Exception {
        final AnthropicClient client = track(AnthropicOkHttpClient.builder()
                .baseUrl("http://" + GATEWAY_HOST_AND_PORT)
                .apiKey("it-test-key")
                .proxy(server.proxy())
                .responseValidation(true)
                .maxRetries(0)
                .build());
        long events;
        try (StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(params(GATEWAY_MODEL))) {
            assertStreamWrapper(stream, true);
            events = stream.stream().count();
        }
        assertEquals(MockAnthropicServer.STREAM_EVENTS, events);
        assertEquals("http://" + GATEWAY_HOST_AND_PORT + "/v1/messages", lastOf(server.requestUris()));
        assertEquals(GATEWAY_HOST_AND_PORT, lastOf(server.requestHosts()));

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(ANTHROPIC, serviceMethod(SERVICE_IMPL, "createStreaming"), null, GATEWAY_HOST_AND_PORT, GATEWAY_HOST,
                        annotation(REQUEST_MODEL, GATEWAY_MODEL),
                        annotation(REQUEST_PARAMS, "stream=true, max_tokens=" + MAX_TOKENS)),
                event(ANTHROPIC_INTERNAL, STREAM_API, null, GATEWAY_HOST_AND_PORT, GATEWAY_HOST, streamCompletion("completed", null, MockAnthropicServer.STREAM_EVENTS, true, GATEWAY_MODEL,
                        annotation(FINISH_REASONS, "end_turn"),
                        annotation(INPUT_TOKENS, 310L),
                        annotation(OUTPUT_TOKENS, 37L),
                        annotation(CACHE_READ_TOKENS, 100L))));
        verifier.verifyTraceCount(0);
    }

    /**
     * The SDK sends the request from another thread, and the future completes on an OkHttp dispatcher thread (on the
     * completionExecutor in the versions that have one, such as 3.15.0): the send and the result are recorded in async
     * child traces of the request event.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createAsync() throws Exception {
        final AnthropicClient client = newClient();

        final Message message = client.async().messages().create(params(MODEL)).get(10, TimeUnit.SECONDS);
        assertEquals(MockAnthropicServer.MESSAGE_ID, message.id());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        // the request event, the HTTP send and the result
        verifier.awaitTraceCount(5, 20, 5000);
        verifier.printCache();
        verifier.verifyTrace(async(
                event(ANTHROPIC, serviceMethod(SERVICE_ASYNC_IMPL, "create"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MODEL),
                        annotation(REQUEST_PARAMS, "stream=false, max_tokens=" + MAX_TOKENS)),
                event(ASYNC, ASYNC_INVOCATION),
                event(ANTHROPIC_INTERNAL, httpClientExecuteAsync()),
                event(ASYNC, ASYNC_INVOCATION),
                asyncCompletion(MODEL)));
        verifier.verifyTraceCount(0);
    }

    /**
     * Every attempt of the call is sent under it: the retry, which the SDK sends from a timer thread (from the
     * completionExecutor in the versions that have one, such as 3.15.0), takes the same RequestOptions as the first
     * attempt.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createAsyncRetry() throws Exception {
        final AnthropicClient client = track(AnthropicOkHttpClient.builder()
                .baseUrl(server.baseUrl())
                .apiKey("it-test-key")
                .maxRetries(1)
                .build());

        final Message message = client.async().messages().create(params(MockAnthropicServer.MODEL_RETRY_ONCE)).get(10, TimeUnit.SECONDS);
        assertEquals(MockAnthropicServer.MESSAGE_ID, message.id());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        // the request event, two HTTP sends and the result
        verifier.awaitTraceCount(7, 20, 5000);
        verifier.printCache();
        verifier.verifyTrace(async(
                event(ANTHROPIC, serviceMethod(SERVICE_ASYNC_IMPL, "create"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MockAnthropicServer.MODEL_RETRY_ONCE),
                        annotation(REQUEST_PARAMS, "stream=false, max_tokens=" + MAX_TOKENS)),
                event(ASYNC, ASYNC_INVOCATION),
                event(ANTHROPIC_INTERNAL, httpClientExecuteAsync()),
                event(ASYNC, ASYNC_INVOCATION),
                event(ANTHROPIC_INTERNAL, httpClientExecuteAsync()),
                event(ASYNC, ASYNC_INVOCATION),
                asyncCompletion(MockAnthropicServer.MODEL_RETRY_ONCE)));
        verifier.verifyTraceCount(0);
    }

    /**
     * An SSE error event (as any I/O error) is thrown by the SDK's innermost SSE sequence, under the observed
     * {@code $transform}. The plugin sees it on the stream that the returned wrapper maps: the call is recorded as
     * failed, with the exception, when it is thrown and not when the caller closes the stream.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingErrorEvent() throws Exception {
        final AnthropicClient client = newClient();
        final AnthropicException error;
        try (StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(params(MockAnthropicServer.MODEL_STREAM_ERROR))) {
            error = assertThrows(AnthropicException.class, () -> stream.stream().count());
        }

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(ANTHROPIC, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MockAnthropicServer.MODEL_STREAM_ERROR),
                        annotation(REQUEST_PARAMS, "stream=true, max_tokens=" + MAX_TOKENS)),
                event(ANTHROPIC_INTERNAL, STREAM_API, error, null, server.hostAndPort(), server.host(), streamCompletion("error", error, 2, false, MockAnthropicServer.MODEL_STREAM_ERROR,
                        annotation(INPUT_TOKENS, 310L),
                        annotation(CACHE_READ_TOKENS, 100L),
                        // added by the agent's exception trace (profiler.exceptiontrace.enable=true in the default profile)
                        annotation(EXCEPTION_CHAIN_ID, anyAnnotationValue()))));
        verifier.verifyTraceCount(0);
    }

    private AnthropicClient newClient() {
        return track(AnthropicOkHttpClient.builder()
                .baseUrl(server.baseUrl())
                .apiKey("it-test-key")
                .maxRetries(0)
                .build());
    }

    private AnthropicClient track(AnthropicClient client) {
        clients.add(client);
        return client;
    }

    private static MessageCreateParams params(String model) {
        return MessageCreateParams.builder()
                .model(model)
                .maxTokens(MAX_TOKENS)
                .addUserMessage("Say hello")
                .build();
    }

    private static Tool tool(String name) {
        return Tool.builder()
                .name(name)
                .inputSchema(Tool.InputSchema.builder().build())
                .build();
    }

    /** MessageCreateParams.Builder.temperature(double) exists up to 2.x: anthropic-java 3.0.0 removed it. */
    private static boolean setTemperature(MessageCreateParams.Builder builder, double temperature) throws Exception {
        final Method method;
        try {
            method = MessageCreateParams.Builder.class.getMethod("temperature", double.class);
        } catch (NoSuchMethodException removedIn3x) {
            return false;
        }
        method.invoke(builder, temperature);
        return true;
    }

    /**
     * The completion event of an async create that the mock answers with its Message: the call, with the request
     * model of the request event, then the response.
     */
    private static ExpectedTrace asyncCompletion(String model) {
        return event(ANTHROPIC_INTERNAL, ASYNC_RESULT_API, null, server.hostAndPort(), server.host(),
                annotation(PROVIDER_NAME, PROVIDER),
                annotation(OPERATION_NAME, OPERATION),
                annotation(REQUEST_MODEL, model),
                annotation(STATUS, "completed"),
                annotation(OPERATION_DURATION, anyAnnotationValue()),
                annotation(RESPONSE_MODEL, model + MockAnthropicServer.RESPONSE_MODEL_SUFFIX),
                annotation(RESPONSE_ID, MockAnthropicServer.MESSAGE_ID),
                annotation(FINISH_REASONS, "tool_use"),
                annotation(TOOL_USE, 2),
                annotation(INPUT_TOKENS, 513L),
                annotation(OUTPUT_TOKENS, 45L),
                annotation(CACHE_READ_TOKENS, 128L),
                annotation(CACHE_WRITE_TOKENS, 64L));
    }

    /**
     * Annotations of a stream completion event, in recording order: the call (with the request model of the request
     * event), then the stream; {@code tail} follows the response id.
     * {@code firstToken}: whether a content_block_delta arrived, which sets the time to first chunk.
     *
     * @param error the exception that failed the stream, or null
     */
    private static ExpectedAnnotation[] streamCompletion(String status, Throwable error, int events, boolean firstToken, String model, ExpectedAnnotation... tail) {
        final List<ExpectedAnnotation> all = new ArrayList<>();
        all.add(annotation(PROVIDER_NAME, PROVIDER));
        all.add(annotation(OPERATION_NAME, OPERATION));
        all.add(annotation(REQUEST_MODEL, model));
        all.add(annotation(REQUEST_STREAM, true));
        all.add(annotation(STATUS, status));
        if (error != null) {
            all.add(annotation(ERROR_TYPE, error.getClass().getName()));
        }
        all.add(annotation(EVENTS, events));
        if (firstToken) {
            all.add(annotation(TIME_TO_FIRST_CHUNK, anyAnnotationValue()));
        }
        all.add(annotation(OPERATION_DURATION, anyAnnotationValue()));
        all.add(annotation(RESPONSE_MODEL, model + MockAnthropicServer.RESPONSE_MODEL_SUFFIX));
        all.add(annotation(RESPONSE_ID, MockAnthropicServer.STREAM_ID));
        all.addAll(Arrays.asList(tail));
        return all.toArray(new ExpectedAnnotation[0]);
    }

    /**
     * The object returned to the caller is the outermost {@code StreamResponseKt$map$1} and carries the plugin's
     * state field. With responseValidation it wraps another map wrapper (JSON mapping), otherwise the SSE response.
     */
    private static void assertStreamWrapper(Object streamResponse, boolean responseValidation) throws Exception {
        final Class<?> wrapperClass = streamResponse.getClass();
        assertEquals(STREAM_RESPONSE_MAP, wrapperClass.getName());
        assertTrue(Arrays.stream(wrapperClass.getInterfaces()).map(Class::getName).anyMatch(STREAM_STATE_ACCESSOR::equals),
                "no " + STREAM_STATE_ACCESSOR + " on " + wrapperClass);

        final Field thisMap = wrapperClass.getDeclaredField("$this_map");
        thisMap.setAccessible(true);
        final String innerClassName = thisMap.get(streamResponse).getClass().getName();
        if (responseValidation) {
            assertEquals(STREAM_RESPONSE_MAP, innerClassName);
        } else {
            assertNotEquals(STREAM_RESPONSE_MAP, innerClassName);
        }
    }

    private static Method serviceMethod(String className, String methodName) throws Exception {
        return Class.forName(className).getDeclaredMethod(methodName, Class.forName(CREATE_PARAMS), Class.forName(REQUEST_OPTIONS));
    }

    private static Method httpClientExecuteAsync() throws Exception {
        return Class.forName(OKHTTP_HTTP_CLIENT).getDeclaredMethod("executeAsync", Class.forName(HTTP_REQUEST), Class.forName(REQUEST_OPTIONS));
    }

    private static String lastOf(List<String> values) {
        return values.get(values.size() - 1);
    }
}
