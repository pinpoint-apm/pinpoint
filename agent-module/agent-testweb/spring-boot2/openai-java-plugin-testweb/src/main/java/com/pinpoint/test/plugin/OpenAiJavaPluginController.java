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

import com.openai.client.OpenAIClient;
import com.openai.core.http.StreamResponse;
import com.openai.models.FunctionDefinition;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionStreamOptions;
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
 * One request per openai-java call pattern traced by the plugin. Error endpoints let the SDK exception propagate, so
 * the transaction is marked as failed.
 */
@RestController
public class OpenAiJavaPluginController {
    private static final String MODEL = "gpt-4o-mini";
    private static final String AZURE_DEPLOYMENT = "gpt-4o";

    private final RequestMappingHandlerMapping handlerMapping;
    private final OpenAIClient openai;
    private final OpenAIClient azure;

    public OpenAiJavaPluginController(RequestMappingHandlerMapping handlerMapping,
                                      @Qualifier("openAiClient") OpenAIClient openai,
                                      @Qualifier("azureOpenAiClient") OpenAIClient azure) {
        this.handlerMapping = handlerMapping;
        this.openai = openai;
        this.azure = azure;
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
        return new ApiLinkPage("openai-java-plugin-testweb")
                .addHrefTag(list)
                .build();
    }

    /** Synchronous create with 3 tools; the mock answers with 2 tool calls and cached prompt tokens. */
    @GetMapping("/chat/create")
    public String create() {
        final ChatCompletion completion = openai.chat().completions().create(ChatCompletionCreateParams.builder()
                .model(MODEL)
                .addUserMessage("What is the weather in Seoul?")
                .temperature(0.2)
                .maxCompletionTokens(256)
                .addFunctionTool(function("get_weather"))
                .addFunctionTool(function("get_time"))
                .addFunctionTool(function("get_news"))
                .build());
        return "completion " + completion.id();
    }

    /** HTTP 429 from the mock: RateLimitException on the OPENAI event. */
    @GetMapping("/chat/create-error")
    public String createError() {
        openai.chat().completions().create(params(MockOpenAiServer.MODEL_RATE_LIMITED));
        return "unexpected success";
    }

    /** CompletableFuture-based create: the result is recorded in an async child trace. */
    @GetMapping("/chat/create-async")
    public String createAsync() throws Exception {
        final ChatCompletion completion = openai.async().chat().completions().create(params(MODEL)).get(10, TimeUnit.SECONDS);
        return "async completion " + completion.id();
    }

    /** stream_options.include_usage, consumed with count() and never closed: completed on the usage chunk. */
    @GetMapping("/chat/stream-usage")
    public String streamWithUsage() {
        return openai.chat().completions().createStreaming(streamParams(MODEL, true)).stream().count()
                + " chunks, stream not closed";
    }

    /** No include_usage, try-with-resources: completed on finish_reason. */
    @GetMapping("/chat/stream")
    public String stream() {
        try (StreamResponse<ChatCompletionChunk> stream = openai.chat().completions().createStreaming(streamParams(MODEL, false))) {
            return stream.stream().count() + " chunks";
        }
    }

    /** The caller stops after 2 chunks and closes the stream: status=closed. */
    @GetMapping("/chat/stream-early-close")
    public String streamEarlyClose() {
        try (StreamResponse<ChatCompletionChunk> stream = openai.chat().completions().createStreaming(streamParams(MODEL, true))) {
            final Iterator<ChatCompletionChunk> iterator = stream.stream().iterator();
            iterator.next();
            iterator.next();
            return "closed after 2 chunks";
        }
    }

    /** Azure resource URL with responseValidation=true: two nested stream wrappers, the outer one observed. */
    @GetMapping("/chat/stream-azure")
    public String streamAzure() {
        try (StreamResponse<ChatCompletionChunk> stream = azure.chat().completions().createStreaming(streamParams(AZURE_DEPLOYMENT, true))) {
            return stream.stream().count() + " chunks (Azure, responseValidation)";
        }
    }

    /** An SSE error event after 2 chunks: the call is recorded as failed, status=error with the exception. */
    @GetMapping("/chat/stream-error-event")
    public String streamErrorEvent() {
        try (StreamResponse<ChatCompletionChunk> stream = openai.chat().completions().createStreaming(streamParams(MockOpenAiServer.MODEL_STREAM_ERROR, true))) {
            return stream.stream().count() + " chunks (unexpected)";
        }
    }

    private static ChatCompletionCreateParams params(String model) {
        return ChatCompletionCreateParams.builder().model(model).addUserMessage("Hello").build();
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
}
