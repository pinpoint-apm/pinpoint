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

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.Tool;
import com.pinpoint.test.common.view.ApiLinkPage;
import com.pinpoint.test.common.view.HrefTag;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * One request per anthropic-java call pattern traced by the plugin. Error endpoints let the SDK exception propagate,
 * so the transaction is marked as failed.
 */
@RestController
public class AnthropicJavaPluginController {
    private static final String MODEL = "claude-sonnet-4-5";
    private static final String GATEWAY_MODEL = "claude-haiku-4-5";
    private static final long MAX_TOKENS = 1024L;

    private final RequestMappingHandlerMapping handlerMapping;
    private final AnthropicClient anthropic;
    private final AnthropicClient gateway;

    public AnthropicJavaPluginController(RequestMappingHandlerMapping handlerMapping,
                                         @Qualifier("anthropicClient") AnthropicClient anthropic,
                                         @Qualifier("gatewayAnthropicClient") AnthropicClient gateway) {
        this.handlerMapping = handlerMapping;
        this.anthropic = anthropic;
        this.gateway = gateway;
    }

    @GetMapping("/")
    String welcome() {
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = this.handlerMapping.getHandlerMethods();
        List<HrefTag> list = new ArrayList<>();
        for (RequestMappingInfo info : handlerMethods.keySet()) {
            for (String path : info.getDirectPaths()) {
                list.add(HrefTag.of(path));
            }
        }
        list.sort(Comparator.comparing(HrefTag::getPath));
        return new ApiLinkPage("anthropic-java-plugin-testweb")
                .addHrefTag(list)
                .build();
    }

    /** Synchronous create with 3 tools and extended thinking; the mock answers with 2 tool_use blocks and cache tokens. */
    @GetMapping("/messages/create")
    public String create() {
        final Message message = anthropic.messages().create(MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(2048L)
                .addUserMessage("What is the weather in Seoul?")
                .enabledThinking(1024L)
                .addTool(tool("get_weather"))
                .addTool(tool("get_time"))
                .addTool(tool("get_news"))
                .build());
        return "message " + message.id();
    }

    /** HTTP 429 from the mock: RateLimitException on the ANTHROPIC event. */
    @GetMapping("/messages/create-error")
    public String createError() {
        anthropic.messages().create(params(MockAnthropicServer.MODEL_RATE_LIMITED));
        return "unexpected success";
    }

    /** CompletableFuture-based create: the result is recorded in an async child trace. */
    @GetMapping("/messages/create-async")
    public String createAsync() throws Exception {
        final Message message = anthropic.async().messages().create(params(MODEL)).get(10, TimeUnit.SECONDS);
        return "async message " + message.id();
    }

    /** Consumed with count() and never closed: completed on message_stop. */
    @GetMapping("/messages/stream")
    public String stream() {
        return anthropic.messages().createStreaming(params(MODEL)).stream().count() + " events, stream not closed";
    }

    /** A tool_use block; try-with-resources. */
    @GetMapping("/messages/stream-tool-use")
    public String streamToolUse() {
        try (StreamResponse<RawMessageStreamEvent> stream = anthropic.messages().createStreaming(params(MockAnthropicServer.MODEL_STREAM_TOOL_USE))) {
            return stream.stream().count() + " events (tool_use)";
        }
    }

    /** The caller stops after 2 events and closes the stream: status=closed. */
    @GetMapping("/messages/stream-early-close")
    public String streamEarlyClose() {
        try (StreamResponse<RawMessageStreamEvent> stream = anthropic.messages().createStreaming(params(MODEL))) {
            final Iterator<RawMessageStreamEvent> iterator = stream.stream().iterator();
            iterator.next();
            iterator.next();
            return "closed after 2 events";
        }
    }

    /** LLM gateway base URL with responseValidation=true: two nested stream wrappers, the outer one observed. */
    @GetMapping("/messages/stream-gateway")
    public String streamGateway() {
        try (StreamResponse<RawMessageStreamEvent> stream = gateway.messages().createStreaming(params(GATEWAY_MODEL))) {
            return stream.stream().count() + " events (gateway, responseValidation)";
        }
    }

    /** An SSE error event after 2 events: the call is recorded as failed, status=error with the exception. */
    @GetMapping("/messages/stream-error-event")
    public String streamErrorEvent() {
        try (StreamResponse<RawMessageStreamEvent> stream = anthropic.messages().createStreaming(params(MockAnthropicServer.MODEL_STREAM_ERROR))) {
            return stream.stream().count() + " events (unexpected)";
        }
    }

    private static MessageCreateParams params(String model) {
        return MessageCreateParams.builder().model(model).maxTokens(MAX_TOKENS).addUserMessage("Say hello").build();
    }

    private static Tool tool(String name) {
        return Tool.builder().name(name).inputSchema(Tool.InputSchema.builder().build()).build();
    }
}
