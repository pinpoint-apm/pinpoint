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
package com.pinpoint.test.plugin;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local stand-in for the OpenAI Chat Completions endpoint: no API key, no network access.
 * <p>
 * The response is chosen from the request body:
 * <ul>
 *   <li>{@link #MODEL_RATE_LIMITED}: HTTP 429 with an OpenAI error body (and {@code x-should-retry: false});</li>
 *   <li>{@code "stream":true}: Server-Sent Events, 4 chunks (role, 2 contents, finish_reason=stop), plus a
 *   usage chunk when {@code stream_options.include_usage} is true, then {@code [DONE]};</li>
 *   <li>{@link #MODEL_STREAM_ERROR} with {@code "stream":true}: 2 chunks, then an {@code error} event;</li>
 *   <li>otherwise: a ChatCompletion with 2 tool calls and usage (128 cached prompt tokens).</li>
 * </ul>
 * Requests in absolute form are accepted too, so the server can also act as the HTTP proxy of a client
 * whose base URL points at a host that does not resolve (an Azure OpenAI resource URL).
 */
public class MockOpenAiServer implements HttpHandler, AutoCloseable {
    static final String MODEL_RATE_LIMITED = "fail-model";
    static final String MODEL_STREAM_ERROR = "stream-error-model";
    /** Appended to the requested model to form the response model, like the API's dated snapshots. */
    static final String RESPONSE_MODEL_SUFFIX = "-2024-07-18";

    static final String COMPLETION_ID = "chatcmpl-it-sync";
    static final String STREAM_ID = "chatcmpl-it-stream";

    /** Long enough for the async client to return its future before the response arrives. */
    private static final long RESPONSE_DELAY_MILLIS = 100;
    private static final long FIRST_CHUNK_DELAY_MILLIS = 30;
    private static final long CHUNK_INTERVAL_MILLIS = 10;
    private static final long CREATED = 1764460800L;

    private static final Pattern MODEL = Pattern.compile("\"model\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern STREAM = Pattern.compile("\"stream\"\\s*:\\s*true");
    private static final Pattern INCLUDE_USAGE = Pattern.compile("\"include_usage\"\\s*:\\s*true");

    private final HttpServer server;
    private final ExecutorService executor;

    private MockOpenAiServer(HttpServer server, ExecutorService executor) {
        this.server = server;
        this.executor = executor;
    }

    public static MockOpenAiServer start() throws IOException {
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        final ExecutorService executor = Executors.newCachedThreadPool(new DaemonThreadFactory());
        final MockOpenAiServer mock = new MockOpenAiServer(server, executor);
        server.createContext("/", mock);
        server.setExecutor(executor);
        server.start();
        return mock;
    }

    /** Routes a client's requests for any host to this server. */
    public Proxy proxy() {
        return new Proxy(Proxy.Type.HTTP, server.getAddress());
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            final String body = StreamUtils.copyToString(exchange.getRequestBody(), StandardCharsets.UTF_8);

            final String path = exchange.getRequestURI().getPath();
            if (!"POST".equals(exchange.getRequestMethod()) || path == null || !path.endsWith("/chat/completions")) {
                sendJson(exchange, 404, "{\"error\":{\"message\":\"Unknown path " + path + "\",\"type\":\"invalid_request_error\",\"param\":null,\"code\":null}}");
                return;
            }
            final String model = find(MODEL, body);
            if (MODEL_RATE_LIMITED.equals(model)) {
                exchange.getResponseHeaders().set("x-should-retry", "false");
                sendJson(exchange, 429, "{\"error\":{\"message\":\"Rate limit reached for " + model + " (simulated)\","
                        + "\"type\":\"requests\",\"param\":null,\"code\":\"rate_limit_exceeded\"}}");
                return;
            }
            if (STREAM.matcher(body).find()) {
                sendStream(exchange, model, INCLUDE_USAGE.matcher(body).find());
                return;
            }
            sleep(RESPONSE_DELAY_MILLIS);
            sendJson(exchange, 200, completion(model));
        } finally {
            exchange.close();
        }
    }

    private void sendStream(HttpExchange exchange, String model, boolean includeUsage) throws IOException {
        final List<String> events = new ArrayList<>();
        final String usage = includeUsage ? "null" : null;
        events.add(chunk(model, choice("{\"role\":\"assistant\",\"content\":\"\",\"refusal\":null}", null), usage));
        events.add(chunk(model, choice("{\"content\":\"Hello\"}", null), usage));
        final boolean failMidStream = MODEL_STREAM_ERROR.equals(model);
        if (failMidStream) {
            events.add("{\"error\":{\"message\":\"The server had an error while processing your request.\","
                    + "\"type\":\"server_error\",\"param\":null,\"code\":null}}");
        } else {
            events.add(chunk(model, choice("{\"content\":\" world\"}", null), usage));
            events.add(chunk(model, choice("{}", "stop"), usage));
            if (includeUsage) {
                events.add(chunk(model, "", "{\"prompt_tokens\":210,\"completion_tokens\":37,\"total_tokens\":247}"));
            }
        }

        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);
        final OutputStream out = exchange.getResponseBody();
        try {
            sleep(FIRST_CHUNK_DELAY_MILLIS);
            for (String event : events) {
                write(out, "data: " + event + "\n\n");
                sleep(CHUNK_INTERVAL_MILLIS);
            }
            if (!failMidStream) {
                write(out, "data: [DONE]\n\n");
            }
            out.close();
        } catch (IOException clientClosed) {
            // the client stopped reading and closed the connection
        }
    }

    private static String completion(String model) {
        return "{\"id\":\"" + COMPLETION_ID + "\",\"object\":\"chat.completion\",\"created\":" + CREATED + ","
                + "\"model\":\"" + model + RESPONSE_MODEL_SUFFIX + "\",\"system_fingerprint\":\"fp_it\","
                + "\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":null,\"refusal\":null,"
                + "\"tool_calls\":["
                + "{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"get_weather\",\"arguments\":\"{\\\"city\\\":\\\"Seoul\\\"}\"}},"
                + "{\"id\":\"call_2\",\"type\":\"function\",\"function\":{\"name\":\"get_time\",\"arguments\":\"{\\\"zone\\\":\\\"Asia/Seoul\\\"}\"}}"
                + "]},\"logprobs\":null,\"finish_reason\":\"tool_calls\"}],"
                + "\"usage\":{\"prompt_tokens\":321,\"completion_tokens\":45,\"total_tokens\":366,"
                + "\"prompt_tokens_details\":{\"cached_tokens\":128,\"audio_tokens\":0}}}";
    }

    private static String chunk(String model, String choices, String usage) {
        final StringBuilder sb = new StringBuilder(256);
        sb.append("{\"id\":\"").append(STREAM_ID).append("\",\"object\":\"chat.completion.chunk\",\"created\":").append(CREATED)
                .append(",\"model\":\"").append(model).append(RESPONSE_MODEL_SUFFIX)
                .append("\",\"system_fingerprint\":\"fp_it\",\"choices\":[").append(choices).append(']');
        if (usage != null) {
            sb.append(",\"usage\":").append(usage);
        }
        return sb.append('}').toString();
    }

    private static String choice(String delta, String finishReason) {
        final String reason = finishReason == null ? "null" : "\"" + finishReason + "\"";
        return "{\"index\":0,\"delta\":" + delta + ",\"logprobs\":null,\"finish_reason\":" + reason + "}";
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        final byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        final OutputStream out = exchange.getResponseBody();
        out.write(bytes);
        out.close();
    }

    private static void write(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }


    private static String find(Pattern pattern, String text) {
        final Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static void sleep(long millis) {
        try {
            TimeUnit.MILLISECONDS.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class DaemonThreadFactory implements ThreadFactory {
        @Override
        public Thread newThread(Runnable runnable) {
            final Thread thread = new Thread(runnable, "mock-openai-server");
            thread.setDaemon(true);
            return thread;
        }
    }
}
