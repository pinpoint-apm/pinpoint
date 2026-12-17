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

import com.navercorp.pinpoint.common.util.IOUtils;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local stand-in for the Anthropic Messages endpoint ({@code POST /v1/messages}): no API key, no network access.
 * <p>
 * The response is chosen from the request body:
 * <ul>
 *   <li>{@link #MODEL_RATE_LIMITED}: HTTP 429 with an Anthropic error body (and {@code x-should-retry: false});</li>
 *   <li>{@code "stream":true}: Server-Sent Events. message_start (usage with cache reads), a text block of 2 deltas
 *   with a ping before them, message_delta (end_turn, output tokens only) and message_stop: {@link #STREAM_EVENTS}
 *   events, the ping not counted;</li>
 *   <li>{@link #MODEL_STREAM_TOOL_USE} with {@code "stream":true}: a text block, then a tool_use block, and a
 *   message_delta that also carries the cumulative input and cache counts;</li>
 *   <li>{@link #MODEL_STREAM_ERROR} with {@code "stream":true}: 2 events, then an {@code error} event;</li>
 *   <li>otherwise: a Message with a text block, 2 tool_use blocks and usage with cache reads and writes.</li>
 * </ul>
 * Requests in absolute form are accepted too, so the server can also act as the HTTP proxy of a client
 * whose base URL points at a host that does not resolve (an LLM gateway).
 */
public class MockAnthropicServer implements HttpHandler, AutoCloseable {
    static final String MODEL_RATE_LIMITED = "fail-model";
    static final String MODEL_STREAM_TOOL_USE = "tool-use-model";
    static final String MODEL_STREAM_ERROR = "stream-error-model";
    /** The first request for this model fails with a retryable 500, the next ones succeed. */
    static final String MODEL_RETRY_ONCE = "retry-once-model";
    /** Appended to the requested model to form the response model, like the API's dated snapshots. */
    static final String RESPONSE_MODEL_SUFFIX = "-20250929";

    static final String MESSAGE_ID = "msg_it_sync";
    static final String STREAM_ID = "msg_it_stream";

    /** message_start, content_block_start, 2 content_block_delta, content_block_stop, message_delta, message_stop. */
    static final int STREAM_EVENTS = 7;
    /** message_start, 2 blocks of start/delta/stop, message_delta, message_stop. */
    static final int STREAM_TOOL_USE_EVENTS = 9;

    /** Long enough for the async client to return its future before the response arrives. */
    private static final long RESPONSE_DELAY_MILLIS = 100;
    private static final long FIRST_EVENT_DELAY_MILLIS = 30;
    private static final long EVENT_INTERVAL_MILLIS = 10;

    private static final Pattern MODEL = Pattern.compile("\"model\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern STREAM = Pattern.compile("\"stream\"\\s*:\\s*true");

    private final HttpServer server;
    private final List<String> requestUris = new CopyOnWriteArrayList<>();
    private final List<String> requestHosts = new CopyOnWriteArrayList<>();
    private final AtomicBoolean retryOnceFailed = new AtomicBoolean();

    private MockAnthropicServer(HttpServer server) {
        this.server = server;
    }

    public static MockAnthropicServer start() throws IOException {
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        final MockAnthropicServer mock = new MockAnthropicServer(server);
        server.createContext("/", mock);
        server.start();
        return mock;
    }

    public String host() {
        return server.getAddress().getAddress().getHostAddress();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public String hostAndPort() {
        return host() + ":" + port();
    }

    /** Anthropic-style base URL served by this server: the SDK appends /v1/messages. */
    public String baseUrl() {
        return "http://" + hostAndPort();
    }

    /** Routes a client's requests for any host to this server. */
    public Proxy proxy() {
        return new Proxy(Proxy.Type.HTTP, server.getAddress());
    }

    public List<String> requestUris() {
        return requestUris;
    }

    public List<String> requestHosts() {
        return requestHosts;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            final String body = new String(IOUtils.toByteArray(exchange.getRequestBody()), StandardCharsets.UTF_8);
            requestUris.add(exchange.getRequestURI().toString());
            requestHosts.add(String.valueOf(exchange.getRequestHeaders().getFirst("Host")));

            final String path = exchange.getRequestURI().getPath();
            if (!"POST".equals(exchange.getRequestMethod()) || path == null || !path.endsWith("/v1/messages")) {
                sendJson(exchange, 404, error("not_found_error", "Unknown path " + path));
                return;
            }
            final String model = find(MODEL, body);
            if (MODEL_RATE_LIMITED.equals(model)) {
                exchange.getResponseHeaders().set("x-should-retry", "false");
                sendJson(exchange, 429, error("rate_limit_error", "Number of request tokens has exceeded your per-minute rate limit (simulated)"));
                return;
            }
            if (MODEL_RETRY_ONCE.equals(model) && retryOnceFailed.compareAndSet(false, true)) {
                exchange.getResponseHeaders().set("x-should-retry", "true");
                exchange.getResponseHeaders().set("retry-after-ms", "10");
                sendJson(exchange, 500, error("api_error", "Internal server error (simulated)"));
                return;
            }
            if (STREAM.matcher(body).find()) {
                sendStream(exchange, model);
                return;
            }
            sleep(RESPONSE_DELAY_MILLIS);
            sendJson(exchange, 200, message(model));
        } finally {
            exchange.close();
        }
    }

    private void sendStream(HttpExchange exchange, String model) throws IOException {
        final List<String> events = new ArrayList<>();
        events.add(event("message_start", "{\"type\":\"message_start\",\"message\":{\"id\":\"" + STREAM_ID + "\",\"type\":\"message\","
                + "\"role\":\"assistant\",\"model\":\"" + model + RESPONSE_MODEL_SUFFIX + "\",\"content\":[],\"stop_reason\":null,"
                + "\"stop_sequence\":null,\"usage\":" + usage(210, 0, 100, 1) + "}}"));
        events.add(contentBlockStart(0, "{\"type\":\"text\",\"text\":\"\",\"citations\":null}"));
        final boolean failMidStream = MODEL_STREAM_ERROR.equals(model);
        if (failMidStream) {
            events.add(event("error", "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}"));
        } else if (MODEL_STREAM_TOOL_USE.equals(model)) {
            events.add(textDelta(0, "Let me check."));
            events.add(contentBlockStop(0));
            events.add(contentBlockStart(1, "{\"type\":\"tool_use\",\"id\":\"toolu_it_stream\",\"name\":\"get_weather\",\"input\":{}}"));
            events.add(event("content_block_delta", "{\"type\":\"content_block_delta\",\"index\":1,"
                    + "\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"city\\\": \\\"Seoul\\\"}\"}}"));
            events.add(contentBlockStop(1));
            events.add(messageDelta("tool_use", usage(220, 0, 100, 52)));
            events.add(event("message_stop", "{\"type\":\"message_stop\"}"));
        } else {
            events.add(event("ping", "{\"type\": \"ping\"}"));
            events.add(textDelta(0, "Hello"));
            events.add(textDelta(0, " world"));
            events.add(contentBlockStop(0));
            events.add(messageDelta("end_turn", "{\"output_tokens\":37}"));
            events.add(event("message_stop", "{\"type\":\"message_stop\"}"));
        }

        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);
        final OutputStream out = exchange.getResponseBody();
        try {
            sleep(FIRST_EVENT_DELAY_MILLIS);
            for (String event : events) {
                write(out, event);
                sleep(EVENT_INTERVAL_MILLIS);
            }
            out.close();
        } catch (IOException clientClosed) {
            // the client stopped reading and closed the connection
        }
    }

    private static String message(String model) {
        return "{\"id\":\"" + MESSAGE_ID + "\",\"type\":\"message\",\"role\":\"assistant\","
                + "\"model\":\"" + model + RESPONSE_MODEL_SUFFIX + "\",\"content\":["
                + "{\"type\":\"text\",\"text\":\"Let me check.\",\"citations\":null},"
                + "{\"type\":\"tool_use\",\"id\":\"toolu_it_1\",\"name\":\"get_weather\",\"input\":{\"city\":\"Seoul\"}},"
                + "{\"type\":\"tool_use\",\"id\":\"toolu_it_2\",\"name\":\"get_time\",\"input\":{\"zone\":\"Asia/Seoul\"}}"
                + "],\"stop_reason\":\"tool_use\",\"stop_sequence\":null,\"usage\":" + usage(321, 64, 128, 45) + "}";
    }

    private static String usage(long input, long cacheCreation, long cacheRead, long output) {
        return "{\"input_tokens\":" + input + ",\"cache_creation_input_tokens\":" + cacheCreation
                + ",\"cache_read_input_tokens\":" + cacheRead + ",\"output_tokens\":" + output + ",\"service_tier\":\"standard\"}";
    }

    private static String contentBlockStart(int index, String block) {
        return event("content_block_start", "{\"type\":\"content_block_start\",\"index\":" + index + ",\"content_block\":" + block + "}");
    }

    private static String textDelta(int index, String text) {
        return event("content_block_delta", "{\"type\":\"content_block_delta\",\"index\":" + index
                + ",\"delta\":{\"type\":\"text_delta\",\"text\":\"" + text + "\"}}");
    }

    private static String contentBlockStop(int index) {
        return event("content_block_stop", "{\"type\":\"content_block_stop\",\"index\":" + index + "}");
    }

    private static String messageDelta(String stopReason, String usage) {
        return event("message_delta", "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"" + stopReason
                + "\",\"stop_sequence\":null},\"usage\":" + usage + "}");
    }

    private static String event(String name, String data) {
        return "event: " + name + "\ndata: " + data + "\n\n";
    }

    private static String error(String type, String message) {
        return "{\"type\":\"error\",\"error\":{\"type\":\"" + type + "\",\"message\":\"" + message + "\"},\"request_id\":\"req_it\"}";
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        final byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.getResponseHeaders().set("request-id", "req_it");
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

}
