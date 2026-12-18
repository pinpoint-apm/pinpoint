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
package com.navercorp.pinpoint.it.plugin.openai;

import com.navercorp.pinpoint.bootstrap.plugin.test.ExpectedAnnotation;
import com.navercorp.pinpoint.bootstrap.plugin.test.ExpectedTrace;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifier;
import com.navercorp.pinpoint.bootstrap.plugin.test.PluginTestVerifierHolder;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.core.http.StreamResponse;
import com.openai.errors.OpenAIException;
import com.openai.errors.RateLimitException;
import com.openai.models.FunctionDefinition;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionStreamOptions;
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
 * Runs the openai-java plugin against the real SDK (OkHttp client) and a local mock server.
 * Only SDK API that exists unchanged in 3.0.0 - 4.x is used, because the class is compiled once and run
 * against every version in {@code @Dependency}.
 */
public abstract class OpenAiJavaITBase {
    // Known issue: AsyncContext has no way yet to record a single event under the request from plugin code, so the
    // completion event of a stream or an asynchronous call is not recorded. Enable these tests again with it.
    static final String COMPLETION_EVENT_KNOWN_ISSUE = "completion events of streams and async calls are not recorded yet";

    private static final String OPENAI = "OPENAI";
    private static final String OPENAI_INTERNAL = "OPENAI_INTERNAL";
    private static final String ASYNC = "ASYNC";
    private static final String ASYNC_INVOCATION = "Asynchronous Invocation";
    private static final String STREAM_API = "OpenAI Chat Completion Stream";
    private static final String ASYNC_RESULT_API = "OpenAI Chat Completion Async Result";

    private static final String PROVIDER_NAME = "gen_ai.provider.name";
    private static final String OPERATION_NAME = "gen_ai.operation.name";
    private static final String REQUEST_MODEL = "gen_ai.request.model";
    private static final String REQUEST_STREAM = "gen_ai.request.stream";
    private static final String RESPONSE_MODEL = "gen_ai.response.model";
    private static final String INPUT_TOKENS = "gen_ai.usage.input_tokens";
    private static final String OUTPUT_TOKENS = "gen_ai.usage.output_tokens";
    private static final String CACHE_READ_TOKENS = "gen_ai.usage.cache_read.input_tokens";
    private static final String FINISH_REASONS = "gen_ai.response.finish_reasons";
    private static final String REQUEST_PARAMS = "gen_ai.request.params";
    private static final String RESPONSE_ID = "gen_ai.response.id";
    private static final String TIME_TO_FIRST_CHUNK = "gen_ai.response.time_to_first_chunk";
    private static final String OPERATION_DURATION = "gen_ai.client.operation.duration";
    private static final String STATUS = "gen_ai.status";
    private static final String ERROR_TYPE = "error.type";
    private static final String TOOL_CALLS = "openai.response.tool_calls";
    private static final String CHUNKS = "openai.stream.chunks";
    private static final String EXCEPTION_CHAIN_ID = "ExceptionChainId";

    private static final String PROVIDER = "openai";
    private static final String OPERATION = "chat";

    private static final String SERVICE_IMPL = "com.openai.services.blocking.chat.ChatCompletionServiceImpl";
    private static final String SERVICE_ASYNC_IMPL = "com.openai.services.async.chat.ChatCompletionServiceAsyncImpl";
    private static final String CREATE_PARAMS = "com.openai.models.chat.completions.ChatCompletionCreateParams";
    private static final String REQUEST_OPTIONS = "com.openai.core.RequestOptions";
    private static final String HTTP_REQUEST = "com.openai.core.http.HttpRequest";
    private static final String OKHTTP_HTTP_CLIENT = "com.openai.client.okhttp.OkHttpClient";
    private static final String STREAM_RESPONSE_MAP = "com.openai.core.http.StreamResponseKt$map$1";
    private static final String STREAM_STATE_ACCESSOR = "com.navercorp.pinpoint.plugin.openai.OpenAiStreamStateAccessor";

    private static final String MODEL = "gpt-4o-mini";
    private static final String AZURE_MODEL = "gpt-4o";
    private static final String AZURE_HOST = "my-resource.openai.azure.com";
    private static final String AZURE_HOST_AND_PORT = AZURE_HOST + ":8443";

    private static MockOpenAiServer server;

    private final List<OpenAIClient> clients = new ArrayList<>();

    @BeforeAll
    public static void beforeAll() throws Exception {
        server = MockOpenAiServer.start();
    }

    @AfterAll
    public static void afterAll() {
        if (server != null) {
            server.close();
        }
    }

    @AfterEach
    public void closeClients() {
        for (OpenAIClient client : clients) {
            client.close();
        }
        clients.clear();
    }

    @Test
    public void create() throws Exception {
        final OpenAIClient client = newClient();
        final ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .model(MODEL)
                .addUserMessage("What is the weather in Seoul?")
                .temperature(0.2)
                .maxCompletionTokens(256)
                .addFunctionTool(function("get_weather"))
                .addFunctionTool(function("get_time"))
                .addFunctionTool(function("get_news"))
                .build();

        final ChatCompletion completion = client.chat().completions().create(params);
        assertEquals(MockOpenAiServer.COMPLETION_ID, completion.id());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(event(OPENAI, serviceMethod(SERVICE_IMPL, "create"), null, server.hostAndPort(), server.host(),
                annotation(REQUEST_MODEL, MODEL),
                annotation(REQUEST_PARAMS, "stream=false, temperature=0.2, max_completion_tokens=256, tools=3"),
                // the call, recorded on this event since it ends here
                annotation(PROVIDER_NAME, PROVIDER),
                annotation(OPERATION_NAME, OPERATION),
                annotation(STATUS, "completed"),
                annotation(RESPONSE_MODEL, MODEL + MockOpenAiServer.RESPONSE_MODEL_SUFFIX),
                annotation(RESPONSE_ID, MockOpenAiServer.COMPLETION_ID),
                annotation(FINISH_REASONS, "tool_calls"),
                annotation(TOOL_CALLS, 2),
                annotation(INPUT_TOKENS, 321L),
                annotation(OUTPUT_TOKENS, 45L),
                annotation(CACHE_READ_TOKENS, 128L)));
        verifier.verifyTraceCount(0);
    }

    @Test
    public void createError() throws Exception {
        final OpenAIClient client = newClient();
        final ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .model(MockOpenAiServer.MODEL_RATE_LIMITED)
                .addUserMessage("Hello")
                .build();

        final RateLimitException error = assertThrows(RateLimitException.class, () -> client.chat().completions().create(params));

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(event(OPENAI, serviceMethod(SERVICE_IMPL, "create"), error, null, server.hostAndPort(), server.host(),
                annotation(REQUEST_MODEL, MockOpenAiServer.MODEL_RATE_LIMITED),
                annotation(REQUEST_PARAMS, "stream=false"),
                annotation(PROVIDER_NAME, PROVIDER),
                annotation(OPERATION_NAME, OPERATION),
                annotation(STATUS, "error"),
                annotation(ERROR_TYPE, error.getClass().getName()),
                // added by the agent's exception trace (profiler.exceptiontrace.enable=true in the default profile)
                annotation(EXCEPTION_CHAIN_ID, anyAnnotationValue())));
        verifier.verifyTraceCount(0);
    }

    /**
     * include_usage, consumed with count() and never closed: completion is recorded on the usage chunk.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingWithUsageWithoutClose() throws Exception {
        final OpenAIClient client = newClient();
        final StreamResponse<ChatCompletionChunk> stream = client.chat().completions().createStreaming(streamParams(MODEL, true));
        assertStreamWrapper(stream, false);

        assertEquals(MockOpenAiServer.STREAM_CHUNKS_WITH_USAGE, stream.stream().count());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(OPENAI, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MODEL),
                        annotation(REQUEST_PARAMS, "stream=true, include_usage=true")),
                event(OPENAI_INTERNAL, STREAM_API, null, server.hostAndPort(), server.host(), streamCompletion("completed", null, MockOpenAiServer.STREAM_CHUNKS_WITH_USAGE, MODEL,
                        annotation(FINISH_REASONS, "stop"),
                        annotation(INPUT_TOKENS, 210L),
                        annotation(OUTPUT_TOKENS, 37L))));

        // closing after completion records nothing more
        stream.close();
        verifier.verifyTraceCount(0);
    }

    /**
     * No include_usage, try-with-resources: completion is recorded on finish_reason, the later close() is a no-op.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingWithoutUsage() throws Exception {
        final OpenAIClient client = newClient();
        long chunks;
        try (StreamResponse<ChatCompletionChunk> stream = client.chat().completions().createStreaming(streamParams(MODEL, false))) {
            chunks = stream.stream().count();
        }
        assertEquals(MockOpenAiServer.STREAM_CHUNKS, chunks);

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(OPENAI, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MODEL),
                        annotation(REQUEST_PARAMS, "stream=true, include_usage=false")),
                event(OPENAI_INTERNAL, STREAM_API, null, server.hostAndPort(), server.host(), streamCompletion("completed", null, MockOpenAiServer.STREAM_CHUNKS, MODEL,
                        annotation(FINISH_REASONS, "stop"))));
        verifier.verifyTraceCount(0);
    }

    /**
     * The caller stops after 2 chunks and closes the stream: status=closed.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingClosedEarly() throws Exception {
        final OpenAIClient client = newClient();
        try (StreamResponse<ChatCompletionChunk> stream = client.chat().completions().createStreaming(streamParams(MODEL, true))) {
            final Iterator<ChatCompletionChunk> iterator = stream.stream().iterator();
            iterator.next();
            iterator.next();
        }

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(OPENAI, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MODEL),
                        annotation(REQUEST_PARAMS, "stream=true, include_usage=true")),
                event(OPENAI_INTERNAL, STREAM_API, null, server.hostAndPort(), server.host(), streamCompletion("closed", null, 2, MODEL)));
        verifier.verifyTraceCount(0);
    }

    /**
     * responseValidation=true wraps the stream twice (validate() around the JSON mapping): the outer wrapper is the
     * one observed. The Azure resource URL (routed to the mock server through an HTTP proxy) becomes the destination.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createStreamingWithResponseValidationAndAzureBaseUrl() throws Exception {
        final OpenAIClient client = track(OpenAIOkHttpClient.builder()
                .baseUrl("http://" + AZURE_HOST_AND_PORT)
                .apiKey("it-test-key")
                .proxy(server.proxy())
                .responseValidation(true)
                .maxRetries(0)
                .build());
        long chunks;
        try (StreamResponse<ChatCompletionChunk> stream = client.chat().completions().createStreaming(streamParams(AZURE_MODEL, true))) {
            assertStreamWrapper(stream, true);
            chunks = stream.stream().count();
        }
        assertEquals(MockOpenAiServer.STREAM_CHUNKS_WITH_USAGE, chunks);
        final String requestUri = lastOf(server.requestUris());
        assertTrue(requestUri.startsWith("http://" + AZURE_HOST_AND_PORT + "/openai/deployments/" + AZURE_MODEL + "/chat/completions"), requestUri);
        assertEquals(AZURE_HOST_AND_PORT, lastOf(server.requestHosts()));

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(OPENAI, serviceMethod(SERVICE_IMPL, "createStreaming"), null, AZURE_HOST_AND_PORT, AZURE_HOST,
                        annotation(REQUEST_MODEL, AZURE_MODEL),
                        annotation(REQUEST_PARAMS, "stream=true, include_usage=true")),
                event(OPENAI_INTERNAL, STREAM_API, null, AZURE_HOST_AND_PORT, AZURE_HOST, streamCompletion("completed", null, MockOpenAiServer.STREAM_CHUNKS_WITH_USAGE, AZURE_MODEL,
                        annotation(FINISH_REASONS, "stop"),
                        annotation(INPUT_TOKENS, 210L),
                        annotation(OUTPUT_TOKENS, 37L))));
        verifier.verifyTraceCount(0);
    }

    /**
     * The SDK sends the request from a thread of its own, and the future completes on an OkHttp dispatcher thread:
     * the send and the result are recorded in async child traces of the request event.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createAsync() throws Exception {
        final OpenAIClient client = newClient();
        final ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .model(MODEL)
                .addUserMessage("Hello")
                .build();

        final ChatCompletion completion = client.async().chat().completions().create(params).get(10, TimeUnit.SECONDS);
        assertEquals(MockOpenAiServer.COMPLETION_ID, completion.id());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        // the request event, the HTTP send and the result
        verifier.awaitTraceCount(5, 20, 5000);
        verifier.printCache();
        verifier.verifyTrace(async(
                event(OPENAI, serviceMethod(SERVICE_ASYNC_IMPL, "create"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MODEL),
                        annotation(REQUEST_PARAMS, "stream=false")),
                event(ASYNC, ASYNC_INVOCATION),
                event(OPENAI_INTERNAL, httpClientExecuteAsync()),
                event(ASYNC, ASYNC_INVOCATION),
                asyncCompletion(MODEL)));
        verifier.verifyTraceCount(0);
    }

    /**
     * Every attempt of the call is sent under it: the retry, which the SDK sends from a timer thread, takes the same
     * RequestOptions as the first attempt.
     */
    @Test
    @Disabled(COMPLETION_EVENT_KNOWN_ISSUE)
    public void createAsyncRetry() throws Exception {
        final OpenAIClient client = track(OpenAIOkHttpClient.builder()
                .baseUrl(server.baseUrl())
                .apiKey("it-test-key")
                .maxRetries(1)
                .build());
        final ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .model(MockOpenAiServer.MODEL_RETRY_ONCE)
                .addUserMessage("Hello")
                .build();

        final ChatCompletion completion = client.async().chat().completions().create(params).get(10, TimeUnit.SECONDS);
        assertEquals(MockOpenAiServer.COMPLETION_ID, completion.id());

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        // the request event, two HTTP sends and the result
        verifier.awaitTraceCount(7, 20, 5000);
        verifier.printCache();
        verifier.verifyTrace(async(
                event(OPENAI, serviceMethod(SERVICE_ASYNC_IMPL, "create"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MockOpenAiServer.MODEL_RETRY_ONCE),
                        annotation(REQUEST_PARAMS, "stream=false")),
                event(ASYNC, ASYNC_INVOCATION),
                event(OPENAI_INTERNAL, httpClientExecuteAsync()),
                event(ASYNC, ASYNC_INVOCATION),
                event(OPENAI_INTERNAL, httpClientExecuteAsync()),
                event(ASYNC, ASYNC_INVOCATION),
                asyncCompletion(MockOpenAiServer.MODEL_RETRY_ONCE)));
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
        final OpenAIClient client = newClient();
        final OpenAIException error;
        try (StreamResponse<ChatCompletionChunk> stream = client.chat().completions().createStreaming(streamParams(MockOpenAiServer.MODEL_STREAM_ERROR, true))) {
            error = assertThrows(OpenAIException.class, () -> stream.stream().count());
        }

        final PluginTestVerifier verifier = PluginTestVerifierHolder.getInstance();
        verifier.printCache();
        verifier.verifyTrace(
                event(OPENAI, serviceMethod(SERVICE_IMPL, "createStreaming"), null, server.hostAndPort(), server.host(),
                        annotation(REQUEST_MODEL, MockOpenAiServer.MODEL_STREAM_ERROR),
                        annotation(REQUEST_PARAMS, "stream=true, include_usage=true")),
                event(OPENAI_INTERNAL, STREAM_API, error, null, server.hostAndPort(), server.host(), streamCompletion("error", error, 2, MockOpenAiServer.MODEL_STREAM_ERROR,
                        // added by the agent's exception trace (profiler.exceptiontrace.enable=true in the default profile)
                        annotation(EXCEPTION_CHAIN_ID, anyAnnotationValue()))));
        verifier.verifyTraceCount(0);
    }

    private OpenAIClient newClient() {
        return track(OpenAIOkHttpClient.builder()
                .baseUrl(server.baseUrl())
                .apiKey("it-test-key")
                .maxRetries(0)
                .build());
    }

    private OpenAIClient track(OpenAIClient client) {
        clients.add(client);
        return client;
    }

    private static ChatCompletionCreateParams streamParams(String model, boolean includeUsage) {
        final ChatCompletionCreateParams.Builder builder = ChatCompletionCreateParams.builder()
                .model(model)
                .addUserMessage("Say hello");
        if (includeUsage) {
            builder.streamOptions(ChatCompletionStreamOptions.builder().includeUsage(true).build());
        }
        return builder.build();
    }

    private static FunctionDefinition function(String name) {
        return FunctionDefinition.builder().name(name).build();
    }

    /**
     * The completion event of an async create that the mock answers with its ChatCompletion: the call, with the request
     * model of the request event, then the response.
     */
    private static ExpectedTrace asyncCompletion(String model) {
        return event(OPENAI_INTERNAL, ASYNC_RESULT_API, null, server.hostAndPort(), server.host(),
                annotation(PROVIDER_NAME, PROVIDER),
                annotation(OPERATION_NAME, OPERATION),
                annotation(REQUEST_MODEL, model),
                annotation(STATUS, "completed"),
                annotation(OPERATION_DURATION, anyAnnotationValue()),
                annotation(RESPONSE_MODEL, model + MockOpenAiServer.RESPONSE_MODEL_SUFFIX),
                annotation(RESPONSE_ID, MockOpenAiServer.COMPLETION_ID),
                annotation(FINISH_REASONS, "tool_calls"),
                annotation(TOOL_CALLS, 2),
                annotation(INPUT_TOKENS, 321L),
                annotation(OUTPUT_TOKENS, 45L),
                annotation(CACHE_READ_TOKENS, 128L));
    }

    /**
     * Annotations of a stream completion event, in recording order: the call (with the request model of the request
     * event), then the stream; {@code tail} follows the response id.
     *
     * @param error the exception that failed the stream, or null
     */
    private static ExpectedAnnotation[] streamCompletion(String status, Throwable error, int chunks, String model, ExpectedAnnotation... tail) {
        final List<ExpectedAnnotation> all = new ArrayList<>();
        all.add(annotation(PROVIDER_NAME, PROVIDER));
        all.add(annotation(OPERATION_NAME, OPERATION));
        all.add(annotation(REQUEST_MODEL, model));
        all.add(annotation(REQUEST_STREAM, true));
        all.add(annotation(STATUS, status));
        if (error != null) {
            all.add(annotation(ERROR_TYPE, error.getClass().getName()));
        }
        all.add(annotation(CHUNKS, chunks));
        all.add(annotation(TIME_TO_FIRST_CHUNK, anyAnnotationValue()));
        all.add(annotation(OPERATION_DURATION, anyAnnotationValue()));
        all.add(annotation(RESPONSE_MODEL, model + MockOpenAiServer.RESPONSE_MODEL_SUFFIX));
        all.add(annotation(RESPONSE_ID, MockOpenAiServer.STREAM_ID));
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
